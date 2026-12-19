package com.xzmobile.platform.multiauth.channel;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.OAuthStatePayload;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;

/**
 * Template base class for OAuth2 / third-party interactive redirect authentication channels.
 * Enforces one-time state persistence and atomic state consumption to prevent CSRF and replay.
 */
public abstract class AbstractOAuthChannelAdapter implements AuthChannelAdapter {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    protected final AuthStateStore stateStore;
    protected final MultiAuthProperties properties;

    protected AbstractOAuthChannelAdapter(AuthStateStore stateStore, MultiAuthProperties properties) {
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public final OAuthAuthorizeUrlResponse buildAuthorizeUrl(OAuthAuthorizeRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "OAuth authorize request must not be null");
        }
        String appKey = request.resolvedAppKey();
        if (!supportsAppKey(appKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported appKey [" + appKey + "] for channel [" + channel() + "]");
        }

        String state = generateRandomState();
        long ttlSeconds = Math.max(1L, properties.getSecurity().getOauthStateTtlSeconds());
        OAuthStatePayload payload = new OAuthStatePayload(
                channel(),
                appKey,
                request.getRedirectUri(),
                request.getScope(),
                request.getExtras());
        stateStore.saveOAuthState(state, payload, Duration.ofSeconds(ttlSeconds));

        AuthContext safeContext = context != null ? context : AuthContext.empty();
        String authorizeUrl = doBuildAuthorizeUrl(appKey, state, request, safeContext);
        return new OAuthAuthorizeUrlResponse(authorizeUrl, state, ttlSeconds);
    }

    @Override
    public final AuthIdentity authenticate(AuthLoginRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Auth login request must not be null");
        }
        if (!StringUtils.hasText(request.getState())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_OAUTH_STATE, "OAuth state must not be empty");
        }
        OAuthStatePayload statePayload = stateStore.consumeOAuthState(request.getState().trim())
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.INVALID_OAUTH_STATE,
                        "OAuth state is expired, missing, or already consumed"));

        if (!channel().equals(statePayload.getChannel())) {
            throw new MultiAuthException(
                    AuthErrorCode.INVALID_OAUTH_STATE,
                    "OAuth state channel mismatch");
        }

        String appKey = StringUtils.hasText(statePayload.getAppKey())
                ? statePayload.getAppKey()
                : request.resolvedAppKey();
        if (!supportsAppKey(appKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported appKey [" + appKey + "] for channel [" + channel() + "]");
        }

        AuthContext safeContext = context != null ? context : AuthContext.empty();
        AuthIdentity identity = exchangeIdentity(request, statePayload, safeContext);
        if (identity == null || !StringUtils.hasText(identity.getPrincipalId())) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "OAuth provider returned an empty identity");
        }
        if (!StringUtils.hasText(identity.getChannel())) {
            identity.setChannel(channel());
        }
        if (!StringUtils.hasText(identity.getAppKey())) {
            identity.setAppKey(appKey);
        }
        return identity;
    }

    /**
     * Build the provider-specific OAuth2 authorize URL using the generated state.
     */
    protected abstract String doBuildAuthorizeUrl(
            String appKey,
            String state,
            OAuthAuthorizeRequest request,
            AuthContext context);

    /**
     * Exchange the callback authorization code for a standardized {@link AuthIdentity}.
     */
    protected abstract AuthIdentity exchangeIdentity(
            AuthLoginRequest request,
            OAuthStatePayload statePayload,
            AuthContext context);

    protected String generateRandomState() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

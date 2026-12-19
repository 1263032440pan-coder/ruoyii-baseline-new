package com.xzmobile.platform.multiauth.core;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.security.AuthRateLimit;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;

/**
 * Aspect 3 unified authentication, registration, and binding orchestration facade.
 *
 * @param <U> host user type
 * @param <T> host-issued business token type
 */
public class MultiAuthService<U, T> implements MultiAuthOperations {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthChannelRegistry channelRegistry;
    private final AuthUserResolver<U> userResolver;
    private final AuthTokenIssuer<U, T> tokenIssuer;
    private final AuthStateStore stateStore;
    private final MultiAuthProperties properties;

    public MultiAuthService(
            AuthChannelRegistry channelRegistry,
            AuthUserResolver<U> userResolver,
            AuthTokenIssuer<U, T> tokenIssuer,
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        this.channelRegistry = Objects.requireNonNull(channelRegistry, "channelRegistry must not be null");
        this.userResolver = Objects.requireNonNull(userResolver, "userResolver must not be null");
        this.tokenIssuer = Objects.requireNonNull(tokenIssuer, "tokenIssuer must not be null");
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public OAuthAuthorizeUrlResponse authorizeUrl(OAuthAuthorizeRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "OAuth authorize request must not be null");
        }
        AuthContext safeContext = safeContext(context);
        AuthChannelAdapter adapter = channelRegistry.getRequiredAdapter(request.getChannel(), request.resolvedAppKey());
        return adapter.buildAuthorizeUrl(request, safeContext);
    }

    @Override
    @AuthRateLimit
    public void sendChallenge(ChallengeSendRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Challenge send request must not be null");
        }
        AuthContext safeContext = safeContext(context);
        AuthChannelAdapter adapter = channelRegistry.getRequiredAdapter(request.getChannel(), request.resolvedAppKey());
        adapter.sendChallenge(request, safeContext);
    }

    @Override
    public AuthResult<T> login(AuthLoginRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Auth login request must not be null");
        }
        AuthContext safeContext = safeContext(context);
        if (safeContext.getAttributes() != null) {
            safeContext.getAttributes().remove(AuthContext.ATTR_AUTHENTICATED_USER);
        }

        AuthChannelAdapter adapter = channelRegistry.getRequiredAdapter(request.getChannel(), request.resolvedAppKey());
        AuthIdentity identity = adapter.authenticate(request, safeContext);
        validateIdentity(identity);

        Optional<U> existing = resolveUserOrCached(identity, safeContext);
        if (existing.isPresent()) {
            T token = tokenIssuer.issue(existing.get(), identity, safeContext);
            return AuthResult.authenticated(identity.getChannel(), token);
        }

        if (properties.isAutoRegister()) {
            U registeredUser = registerWithDistributedLock(identity, buildAutoRegisterPayload(identity), safeContext);
            T token = tokenIssuer.issue(registeredUser, identity, safeContext);
            return AuthResult.authenticated(identity.getChannel(), token);
        }

        long pendingTtlSeconds = Math.max(1L, properties.getSecurity().getPendingTokenTtlSeconds());
        String pendingToken = generatePendingToken();
        stateStore.savePendingIdentity(pendingToken, identity, Duration.ofSeconds(pendingTtlSeconds));
        return AuthResult.needBindOrProfile(identity.getChannel(), pendingToken, pendingTtlSeconds);
    }

    @Override
    public AuthResult<T> register(AuthRegisterPayload payload, AuthContext context) {
        if (payload == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Register payload must not be null");
        }
        AuthContext safeContext = safeContext(context);
        AuthIdentity identity;
        if (StringUtils.hasText(payload.getPendingToken())) {
            identity = stateStore.consumePendingIdentity(payload.getPendingToken().trim())
                    .orElseThrow(() -> new MultiAuthException(
                            AuthErrorCode.PENDING_TOKEN_EXPIRED,
                            "Pending token is expired or invalid"));
            channelRegistry.getRequiredAdapter(identity.getChannel(), identity.getAppKey());
        } else {
            AuthChannelAdapter adapter = channelRegistry.getRequiredAdapter(
                    payload.getChannel(),
                    payload.resolvedAppKey());
            identity = adapter.prepareForRegister(payload, safeContext);
        }
        validateIdentity(identity);

        Duration lockTtl = Duration.ofSeconds(Math.max(1L, properties.getSecurity().getRegisterLockTtlSeconds()));
        String lockToken = stateStore.tryAcquireRegisterLock(identity.getChannel(), identity.getPrincipalId(), lockTtl)
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.CONCURRENT_AUTH_LOCKED,
                        "Concurrent registration in progress, please retry"));
        U registeredUser;
        try {
            if (userResolver.findUser(identity, safeContext).isPresent()) {
                throw new MultiAuthException(
                        AuthErrorCode.BAD_REQUEST,
                        "Account already exists for channel [" + identity.getChannel() + "]");
            }
            registeredUser = userResolver.registerUser(identity, payload, safeContext);
        } finally {
            stateStore.releaseRegisterLock(identity.getChannel(), identity.getPrincipalId(), lockToken);
        }

        T token = tokenIssuer.issue(registeredUser, identity, safeContext);
        return AuthResult.authenticated(identity.getChannel(), token);
    }

    @Override
    public AuthResult<T> bind(AuthBindPayload payload, AuthContext context) {
        if (payload == null || !StringUtils.hasText(payload.getPendingToken())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Pending token is required for binding");
        }
        AuthContext safeContext = safeContext(context);
        AuthIdentity pendingIdentity = stateStore.consumePendingIdentity(payload.getPendingToken().trim())
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.PENDING_TOKEN_EXPIRED,
                        "Pending token is expired or invalid"));

        if (StringUtils.hasText(payload.getBindChannel())) {
            AuthChannelAdapter bindAdapter = channelRegistry.getRequiredAdapter(
                    payload.getBindChannel(),
                    payload.resolvedBindAppKey());
            AuthLoginRequest bindVerifyRequest = new AuthLoginRequest();
            bindVerifyRequest.setChannel(bindAdapter.channel());
            bindVerifyRequest.setAppKey(payload.resolvedBindAppKey());
            bindVerifyRequest.setScene("bind");
            bindVerifyRequest.setPrincipal(payload.getPrincipal());
            bindVerifyRequest.setCredential(payload.getCredential());
            bindVerifyRequest.setExtras(payload.getExtras());
            AuthContext bindContext = AuthContext.builder()
                    .clientIp(safeContext.getClientIp())
                    .userAgent(safeContext.getUserAgent())
                    .clientType(safeContext.getClientType())
                    .headers(safeContext.getHeaders())
                    .build();
            bindAdapter.authenticate(bindVerifyRequest, bindContext);
        }

        U boundUser = userResolver.bindUser(pendingIdentity, payload, safeContext);
        T token = tokenIssuer.issue(boundUser, pendingIdentity, safeContext);
        return AuthResult.authenticated(pendingIdentity.getChannel(), token);
    }

    private U registerWithDistributedLock(
            AuthIdentity identity,
            AuthRegisterPayload payload,
            AuthContext context) {
        Duration lockTtl = Duration.ofSeconds(Math.max(1L, properties.getSecurity().getRegisterLockTtlSeconds()));
        String lockToken = stateStore.tryAcquireRegisterLock(identity.getChannel(), identity.getPrincipalId(), lockTtl)
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.CONCURRENT_AUTH_LOCKED,
                        "Concurrent registration in progress, please retry"));
        try {
            Optional<U> doubleChecked = userResolver.findUser(identity, context);
            if (doubleChecked.isPresent()) {
                return doubleChecked.get();
            }
            return userResolver.registerUser(identity, payload, context);
        } finally {
            stateStore.releaseRegisterLock(identity.getChannel(), identity.getPrincipalId(), lockToken);
        }
    }

    @SuppressWarnings("unchecked")
    private Optional<U> resolveUserOrCached(AuthIdentity identity, AuthContext context) {
        if (context.getAttributes() != null) {
            Object cached = context.getAttributes().get(AuthContext.ATTR_AUTHENTICATED_USER);
            if (cached != null) {
                return Optional.of((U) cached);
            }
        }
        return userResolver.findUser(identity, context);
    }

    private static AuthRegisterPayload buildAutoRegisterPayload(AuthIdentity identity) {
        AuthRegisterPayload payload = new AuthRegisterPayload();
        payload.setChannel(identity.getChannel());
        payload.setAppKey(identity.getAppKey());
        payload.setPrincipal(identity.getPrincipalId());
        payload.setNickname(identity.getNickname());
        payload.setAvatar(identity.getAvatar());
        return payload;
    }

    private static void validateIdentity(AuthIdentity identity) {
        if (identity == null
                || !StringUtils.hasText(identity.getChannel())
                || !StringUtils.hasText(identity.getPrincipalId())) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Authentication channel returned an incomplete identity");
        }
    }

    private static AuthContext safeContext(AuthContext context) {
        return context != null ? context : AuthContext.empty();
    }

    private static String generatePendingToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}

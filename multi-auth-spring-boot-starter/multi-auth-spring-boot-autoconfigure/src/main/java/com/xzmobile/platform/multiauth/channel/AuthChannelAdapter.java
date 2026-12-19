package com.xzmobile.platform.multiauth.channel;

import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import org.springframework.util.StringUtils;

/**
 * Top-level strategy contract for all authentication channels (single-step credentials,
 * OAuth2 redirects, and asynchronous challenge codes).
 */
public interface AuthChannelAdapter {

    String DEFAULT_APP_KEY = AuthLoginRequest.DEFAULT_APP_KEY;

    /**
     * Unique channel identifier, e.g. "password", "wechat-mp", "sms", "email".
     */
    String channel();

    /**
     * Whether this adapter supports the given appKey.
     */
    default boolean supportsAppKey(String appKey) {
        return true;
    }

    /**
     * Whether the channel (and appKey) is enabled by configuration.
     */
    default boolean isEnabled(String appKey) {
        return true;
    }

    /**
     * Build an OAuth2 authorization redirect URL for channels supporting interactive authorization.
     */
    default OAuthAuthorizeUrlResponse buildAuthorizeUrl(OAuthAuthorizeRequest request, AuthContext context) {
        throw new MultiAuthException(
                AuthErrorCode.UNSUPPORTED_OPERATION,
                "Channel [" + channel() + "] does not support OAuth authorize URL generation");
    }

    /**
     * Send an asynchronous challenge (such as SMS or email OTP) to the user's target endpoint.
     */
    default void sendChallenge(ChallengeSendRequest request, AuthContext context) {
        throw new MultiAuthException(
                AuthErrorCode.UNSUPPORTED_OPERATION,
                "Channel [" + channel() + "] does not support challenge sending");
    }

    /**
     * Verify channel credentials/code/OAuth callback and return a standardized {@link AuthIdentity}.
     */
    AuthIdentity authenticate(AuthLoginRequest request, AuthContext context);

    /**
     * Prepare a verified {@link AuthIdentity} for explicit channel registration.
     */
    default AuthIdentity prepareForRegister(AuthRegisterPayload payload, AuthContext context) {
        if (payload == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Register payload must not be null");
        }
        AuthLoginRequest request = new AuthLoginRequest();
        request.setChannel(channel());
        request.setAppKey(StringUtils.hasText(payload.getAppKey()) ? payload.getAppKey() : DEFAULT_APP_KEY);
        request.setScene("register");
        request.setPrincipal(payload.getPrincipal());
        request.setCredential(payload.getCredential());
        return authenticate(request, context);
    }
}

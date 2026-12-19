package com.xzmobile.platform.multiauth.exception;

/**
 * Standard error codes for multi-channel authentication.
 */
public enum AuthErrorCode {

    CHANNEL_NOT_SUPPORTED("CHANNEL_NOT_SUPPORTED", 400, "Unsupported authentication channel"),
    CHANNEL_DISABLED("CHANNEL_DISABLED", 403, "Authentication channel is disabled"),
    INVALID_CREDENTIALS("INVALID_CREDENTIALS", 401, "Invalid authentication credentials"),
    CHALLENGE_EXPIRED_OR_INVALID("CHALLENGE_EXPIRED_OR_INVALID", 400, "Challenge code expired or invalid"),
    CHALLENGE_ATTEMPTS_EXCEEDED("CHALLENGE_ATTEMPTS_EXCEEDED", 429, "Maximum challenge verification attempts exceeded"),
    RATE_LIMITED("RATE_LIMITED", 429, "Too many requests, please try again later"),
    REPLAY_REJECTED("REPLAY_REJECTED", 403, "Replay request rejected"),
    INVALID_OAUTH_STATE("INVALID_OAUTH_STATE", 400, "OAuth state is expired or invalid"),
    PENDING_TOKEN_EXPIRED("PENDING_TOKEN_EXPIRED", 400, "Pending token is expired or invalid"),
    CONCURRENT_AUTH_LOCKED("CONCURRENT_AUTH_LOCKED", 409, "Concurrent authentication in progress, please retry"),
    THIRD_PARTY_API_ERROR("THIRD_PARTY_API_ERROR", 502, "Third-party authentication provider error"),
    UNSUPPORTED_OPERATION("UNSUPPORTED_OPERATION", 400, "Operation is not supported for this channel"),
    BAD_REQUEST("BAD_REQUEST", 400, "Invalid authentication request"),
    IDENTITY_ALREADY_BOUND("IDENTITY_ALREADY_BOUND", 409, "Authentication identity is already bound to another account"),
    CANNOT_UNBIND_LAST_CHANNEL("CANNOT_UNBIND_LAST_CHANNEL", 400, "Cannot unbind the last remaining login channel");

    private final String code;
    private final int defaultHttpStatus;
    private final String defaultMessage;

    AuthErrorCode(String code, int defaultHttpStatus, String defaultMessage) {
        this.code = code;
        this.defaultHttpStatus = defaultHttpStatus;
        this.defaultMessage = defaultMessage;
    }

    public String getCode() {
        return code;
    }

    public int getDefaultHttpStatus() {
        return defaultHttpStatus;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}

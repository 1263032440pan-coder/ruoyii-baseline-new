package com.xzmobile.platform.multiauth.exception;

import java.util.Objects;

/**
 * Domain exception thrown by the multi-auth starter without coupling to any host response wrapper.
 */
public class MultiAuthException extends RuntimeException {

    private final AuthErrorCode errorCode;
    private final String code;
    private final int httpStatus;

    public MultiAuthException(AuthErrorCode errorCode) {
        this(errorCode, Objects.requireNonNull(errorCode, "errorCode must not be null").getDefaultMessage());
    }

    public MultiAuthException(AuthErrorCode errorCode, String message) {
        this(errorCode, message, Objects.requireNonNull(errorCode, "errorCode must not be null").getDefaultHttpStatus());
    }

    public MultiAuthException(AuthErrorCode errorCode, String message, int httpStatus) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.code = errorCode.getCode();
        this.httpStatus = httpStatus;
    }

    public MultiAuthException(AuthErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.code = errorCode.getCode();
        this.httpStatus = errorCode.getDefaultHttpStatus();
    }

    public AuthErrorCode getErrorCode() {
        return errorCode;
    }

    public String getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}

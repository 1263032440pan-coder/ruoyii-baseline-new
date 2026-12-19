package com.xzmobile.platform.multiauth.web;

import java.time.Instant;

/**
 * Clean JSON error payload returned by {@link MultiAuthExceptionHandler}.
 */
public class MultiAuthErrorResponse {

    private String code;
    private String message;
    private Instant timestamp;

    public MultiAuthErrorResponse() {
    }

    public MultiAuthErrorResponse(String code, String message, Instant timestamp) {
        this.code = code;
        this.message = message;
        this.timestamp = timestamp;
    }

    public static MultiAuthErrorResponse of(String code, String message) {
        return new MultiAuthErrorResponse(code, message, Instant.now());
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }
}

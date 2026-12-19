package com.xzmobile.platform.multiauth.http;

import org.springframework.context.ApplicationEvent;

import java.time.Instant;

/**
 * Aspect 4 event published after every outbound HTTP request made by {@link MultiAuthHttpExecutor}.
 * All sensitive URL parameters and body fields are pre-masked with {@code ***}.
 */
public class MultiAuthOutboundHttpEvent extends ApplicationEvent {

    private final String channel;
    private final String method;
    private final String maskedUrl;
    private final Integer statusCode;
    private final String maskedRequestBody;
    private final String maskedResponseBody;
    private final long durationMs;
    private final String errorMessage;
    private final Instant occurredAt;

    public MultiAuthOutboundHttpEvent(
            Object source,
            String channel,
            String method,
            String maskedUrl,
            Integer statusCode,
            String maskedRequestBody,
            String maskedResponseBody,
            long durationMs,
            String errorMessage) {
        super(source);
        this.channel = channel;
        this.method = method;
        this.maskedUrl = maskedUrl;
        this.statusCode = statusCode;
        this.maskedRequestBody = maskedRequestBody;
        this.maskedResponseBody = maskedResponseBody;
        this.durationMs = durationMs;
        this.errorMessage = errorMessage;
        this.occurredAt = Instant.now();
    }

    public String getChannel() {
        return channel;
    }

    public String getMethod() {
        return method;
    }

    public String getMaskedUrl() {
        return maskedUrl;
    }

    public Integer getStatusCode() {
        return statusCode;
    }

    public String getMaskedRequestBody() {
        return maskedRequestBody;
    }

    public String getMaskedResponseBody() {
        return maskedResponseBody;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}

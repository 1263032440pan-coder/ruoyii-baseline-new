package com.xzmobile.platform.multiauth.channel.sms;

/**
 * Strategy interface for built-in SMS provider implementations routed by {@link RoutingSmsSender}.
 */
public interface SmsSenderStrategy {

    /**
     * Returns whether this strategy handles the given provider identifier (case-insensitive).
     */
    boolean supports(String provider);

    /**
     * Send an SMS verification code through this provider.
     */
    void send(String appKey, String phone, String code, String scene);
}

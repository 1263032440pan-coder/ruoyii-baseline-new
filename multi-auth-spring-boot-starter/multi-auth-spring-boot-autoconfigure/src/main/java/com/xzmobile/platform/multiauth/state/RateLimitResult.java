package com.xzmobile.platform.multiauth.state;

/**
 * Atomic outcome of checking and recording rate limits for sensitive auth operations.
 */
public enum RateLimitResult {
    ALLOWED,
    COOLDOWN,
    DAILY_TARGET_EXCEEDED,
    IP_LIMIT_EXCEEDED
}

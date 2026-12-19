package com.xzmobile.platform.multiauth.security;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.RateLimitResult;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Objects;

/**
 * Programmatic guard delegating rate-limit checks to {@link AuthStateStore}.
 */
public class RateLimitGuard {

    private final AuthStateStore stateStore;
    private final MultiAuthProperties properties;

    public RateLimitGuard(AuthStateStore stateStore, MultiAuthProperties properties) {
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public void checkAndRecord(
            String channel,
            String target,
            String clientIp,
            long cooldownSecondsOverride,
            int dailyLimitPerTargetOverride,
            int dailyLimitPerIpOverride) {
        String safeChannel = StringUtils.hasText(channel) ? channel.trim() : "default";
        String safeTarget = StringUtils.hasText(target) ? target.trim() : "_anonymous_";

        MultiAuthProperties.SecurityProperties security = properties.getSecurity();
        long cooldownSeconds = cooldownSecondsOverride >= 0L
                ? cooldownSecondsOverride
                : security.getCooldownSeconds();
        int dailyTarget = dailyLimitPerTargetOverride >= 0
                ? dailyLimitPerTargetOverride
                : security.getDailyLimitPerTarget();
        int dailyIp = dailyLimitPerIpOverride >= 0
                ? dailyLimitPerIpOverride
                : security.getDailyLimitPerIp();

        RateLimitResult result = stateStore.checkAndRecordRateLimit(
                safeChannel,
                safeTarget,
                clientIp,
                Duration.ofSeconds(Math.max(0L, cooldownSeconds)),
                dailyTarget,
                dailyIp);

        if (result == RateLimitResult.COOLDOWN) {
            throw new MultiAuthException(
                    AuthErrorCode.RATE_LIMITED,
                    "Operation is in cooldown window, please retry later");
        }
        if (result == RateLimitResult.DAILY_TARGET_EXCEEDED) {
            throw new MultiAuthException(
                    AuthErrorCode.RATE_LIMITED,
                    "Daily request limit exceeded for target");
        }
        if (result == RateLimitResult.IP_LIMIT_EXCEEDED) {
            throw new MultiAuthException(
                    AuthErrorCode.RATE_LIMITED,
                    "Daily request limit exceeded for client IP");
        }
    }
}

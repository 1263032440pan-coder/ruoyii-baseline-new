package com.xzmobile.platform.multiauth.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Aspect 1: Declarative rate-limit annotation guarding challenge sending and sensitive auth operations.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuthRateLimit {

    /**
     * Channel name or SpEL expression (e.g. {@code "#request.channel"}).
     */
    String channel() default "";

    /**
     * Target identifier or SpEL expression (e.g. {@code "#request.target"}).
     */
    String target() default "";

    /**
     * Cooldown interval in seconds; negative uses {@code multi-auth.security.cooldown-seconds}.
     */
    long cooldownSeconds() default -1L;

    /**
     * Per-target daily limit; negative uses {@code multi-auth.security.daily-limit-per-target}.
     */
    int dailyLimitPerTarget() default -1;

    /**
     * Per-IP daily limit; negative uses {@code multi-auth.security.daily-limit-per-ip}.
     */
    int dailyLimitPerIp() default -1;
}

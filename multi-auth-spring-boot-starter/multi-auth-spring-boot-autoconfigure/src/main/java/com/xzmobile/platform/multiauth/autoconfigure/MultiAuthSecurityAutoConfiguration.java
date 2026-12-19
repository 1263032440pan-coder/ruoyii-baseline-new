package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.security.AuthRateLimitAspect;
import com.xzmobile.platform.multiauth.security.RateLimitGuard;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Aspect 1 auto-configuration: rate-limiting guard and {@link AuthRateLimitAspect}.
 */
@AutoConfiguration(after = {MultiAuthRedisAutoConfiguration.class, MultiAuthAutoConfiguration.class})
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthSecurityAutoConfiguration {

    @Bean(name = "multiAuthRateLimitGuard")
    @ConditionalOnBean(AuthStateStore.class)
    @ConditionalOnMissingBean(RateLimitGuard.class)
    public RateLimitGuard multiAuthRateLimitGuard(AuthStateStore stateStore, MultiAuthProperties properties) {
        return new RateLimitGuard(stateStore, properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")
    static class AspectConfiguration {

        @Bean(name = "multiAuthRateLimitAspect")
        @ConditionalOnBean(AuthStateStore.class)
        @ConditionalOnMissingBean(AuthRateLimitAspect.class)
        public AuthRateLimitAspect multiAuthRateLimitAspect(RateLimitGuard rateLimitGuard) {
            return new AuthRateLimitAspect(rateLimitGuard);
        }
    }
}

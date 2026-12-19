package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.RedisAuthStateStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Redis-backed state store auto-configuration. Takes precedence over the in-memory fallback
 * when {@link StringRedisTemplate} is present in the host application context.
 */
@AutoConfiguration(
        afterName = "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration",
        before = MultiAuthAutoConfiguration.class
)
@ConditionalOnClass(StringRedisTemplate.class)
@EnableConfigurationProperties(MultiAuthProperties.class)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthRedisAutoConfiguration {

    @Bean(name = "multiAuthRedisStateStore")
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean(AuthStateStore.class)
    public AuthStateStore multiAuthRedisStateStore(
            StringRedisTemplate stringRedisTemplate,
            MultiAuthProperties properties) {
        return new RedisAuthStateStore(stringRedisTemplate, properties);
    }
}

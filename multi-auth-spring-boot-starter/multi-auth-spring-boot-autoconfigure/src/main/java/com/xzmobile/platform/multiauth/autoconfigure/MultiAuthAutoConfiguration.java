package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Aspect 0: Core auto-configuration entry point for multi-channel authentication.
 */
@AutoConfiguration(afterName = "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration")
@EnableConfigurationProperties(MultiAuthProperties.class)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthAutoConfiguration {

    @Bean(name = "multiAuthStateStore")
    @ConditionalOnMissingBean(AuthStateStore.class)
    public AuthStateStore multiAuthStateStore() {
        return new InMemoryAuthStateStore();
    }
}

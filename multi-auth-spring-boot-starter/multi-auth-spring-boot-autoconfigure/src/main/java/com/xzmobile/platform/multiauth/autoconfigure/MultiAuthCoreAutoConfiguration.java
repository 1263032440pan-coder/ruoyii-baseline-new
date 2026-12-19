package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.channel.password.PasswordAuthAdapter;
import com.xzmobile.platform.multiauth.channel.wechat.WechatMpAdapter;
import com.xzmobile.platform.multiauth.core.AuthChannelRegistry;
import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.core.MultiAuthService;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Aspect 3 auto-configuration: channel adapters, {@link AuthChannelRegistry},
 * and {@link MultiAuthService} orchestration facade.
 */
@AutoConfiguration(
        after = {
                MultiAuthRedisAutoConfiguration.class,
                MultiAuthAutoConfiguration.class,
                MultiAuthSecurityAutoConfiguration.class,
                MultiAuthRestClientAutoConfiguration.class
        },
        before = MultiAuthWebAutoConfiguration.class
)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthCoreAutoConfiguration {

    @Bean(name = "multiAuthPasswordAdapter")
    @ConditionalOnBean(PasswordAuthenticator.class)
    @ConditionalOnMissingBean(PasswordAuthAdapter.class)
    public PasswordAuthAdapter multiAuthPasswordAdapter(
            PasswordAuthenticator<?> passwordAuthenticator,
            MultiAuthProperties properties) {
        return new PasswordAuthAdapter(passwordAuthenticator, properties);
    }

    @Bean(name = "multiAuthWechatMpAdapter")
    @ConditionalOnBean({AuthStateStore.class, MultiAuthHttpExecutor.class})
    @ConditionalOnMissingBean(WechatMpAdapter.class)
    public WechatMpAdapter multiAuthWechatMpAdapter(
            AuthStateStore stateStore,
            MultiAuthProperties properties,
            MultiAuthHttpExecutor httpExecutor) {
        return new WechatMpAdapter(stateStore, properties, httpExecutor);
    }

    @Bean(name = "multiAuthChannelRegistry")
    @ConditionalOnMissingBean(AuthChannelRegistry.class)
    public AuthChannelRegistry multiAuthChannelRegistry(ObjectProvider<AuthChannelAdapter> adapters) {
        return new AuthChannelRegistry(adapters.orderedStream().toList());
    }

    @Bean(name = "multiAuthService")
    @ConditionalOnBean({AuthUserResolver.class, AuthTokenIssuer.class, AuthStateStore.class})
    @ConditionalOnMissingBean(MultiAuthOperations.class)
    @SuppressWarnings({"unchecked", "rawtypes"})
    public MultiAuthService<?, ?> multiAuthService(
            AuthChannelRegistry channelRegistry,
            AuthUserResolver userResolver,
            AuthTokenIssuer tokenIssuer,
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        return new MultiAuthService(channelRegistry, userResolver, tokenIssuer, stateStore, properties);
    }
}

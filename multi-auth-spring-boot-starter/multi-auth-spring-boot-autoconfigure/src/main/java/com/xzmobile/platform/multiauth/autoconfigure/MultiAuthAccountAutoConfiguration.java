package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.account.MultiAuthAccountOperations;
import com.xzmobile.platform.multiauth.account.MultiAuthAccountService;
import com.xzmobile.platform.multiauth.core.AuthChannelRegistry;
import com.xzmobile.platform.multiauth.spi.AuthAccountBindingStore;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.spi.CurrentAuthUserProvider;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.web.MultiAuthAccountController;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Optional auto-configuration for authenticated account multi-channel binding management.
 * Remains completely silent unless a host provides an {@link AuthAccountBindingStore} bean.
 */
@AutoConfiguration(after = {
        MultiAuthAutoConfiguration.class,
        MultiAuthCoreAutoConfiguration.class,
        MultiAuthWebAutoConfiguration.class
})
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(AuthAccountBindingStore.class)
public class MultiAuthAccountAutoConfiguration {

    @Bean(name = "multiAuthAccountOperations")
    @ConditionalOnBean({AuthChannelRegistry.class, AuthUserResolver.class, AuthStateStore.class})
    @ConditionalOnMissingBean(MultiAuthAccountOperations.class)
    public <U> MultiAuthAccountOperations<U> multiAuthAccountOperations(
            AuthChannelRegistry channelRegistry,
            AuthUserResolver<U> userResolver,
            AuthAccountBindingStore<U> bindingStore,
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        return new MultiAuthAccountService<>(
                channelRegistry, userResolver, bindingStore, stateStore, properties);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass({DispatcherServlet.class, WebMvcConfigurer.class})
    @ConditionalOnProperty(prefix = "multi-auth.web", name = "enabled", havingValue = "true", matchIfMissing = true)
    @ConditionalOnBean({
            AuthChannelRegistry.class,
            AuthUserResolver.class,
            AuthStateStore.class,
            CurrentAuthUserProvider.class
    })
    static class AccountWebConfiguration {

        @Bean(name = "multiAuthAccountController")
        @ConditionalOnMissingBean(MultiAuthAccountController.class)
        public <U> MultiAuthAccountController<U> multiAuthAccountController(
                MultiAuthAccountOperations<U> accountOperations,
                CurrentAuthUserProvider<U> currentUserProvider) {
            return new MultiAuthAccountController<>(accountOperations, currentUserProvider);
        }
    }
}

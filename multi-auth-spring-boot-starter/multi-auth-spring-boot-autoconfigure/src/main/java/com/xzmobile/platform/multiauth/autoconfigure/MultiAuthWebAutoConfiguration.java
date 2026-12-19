package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.web.MultiAuthController;
import com.xzmobile.platform.multiauth.web.MultiAuthExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Aspect 2 & Aspect 5 auto-configuration: mounts {@link ReplayProtectionInterceptor} strictly
 * under {@code ${multi-auth.web.base-path:/auth}/**}, exposes {@link MultiAuthController},
 * and registers {@link MultiAuthExceptionHandler}.
 */
@AutoConfiguration(after = {
        MultiAuthRedisAutoConfiguration.class,
        MultiAuthAutoConfiguration.class,
        MultiAuthSecurityAutoConfiguration.class,
        MultiAuthCoreAutoConfiguration.class
})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({DispatcherServlet.class, WebMvcConfigurer.class})
@ConditionalOnExpression("${multi-auth.enabled:true} and ${multi-auth.web.enabled:true}")
public class MultiAuthWebAutoConfiguration {

    @Bean(name = "multiAuthReplayProtectionInterceptor")
    @ConditionalOnBean(AuthStateStore.class)
    @ConditionalOnMissingBean(ReplayProtectionInterceptor.class)
    public ReplayProtectionInterceptor multiAuthReplayProtectionInterceptor(
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        return new ReplayProtectionInterceptor(stateStore, properties);
    }

    @Bean(name = "multiAuthWebMvcConfigurer")
    @ConditionalOnBean(ReplayProtectionInterceptor.class)
    public WebMvcConfigurer multiAuthWebMvcConfigurer(
            ReplayProtectionInterceptor replayProtectionInterceptor,
            MultiAuthProperties properties) {
        String pattern = normalizeBasePath(properties.getWeb().getBasePath()) + "/**";
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(replayProtectionInterceptor).addPathPatterns(pattern);
            }
        };
    }

    @Bean(name = "multiAuthController")
    @ConditionalOnBean(MultiAuthOperations.class)
    @ConditionalOnMissingBean(MultiAuthController.class)
    public MultiAuthController multiAuthController(MultiAuthOperations operations) {
        return new MultiAuthController(operations);
    }

    @Bean(name = "multiAuthExceptionHandler")
    @ConditionalOnMissingBean(MultiAuthExceptionHandler.class)
    public MultiAuthExceptionHandler multiAuthExceptionHandler() {
        return new MultiAuthExceptionHandler();
    }

    private static String normalizeBasePath(String basePath) {
        String path = StringUtils.hasText(basePath) ? basePath.trim() : "/auth";
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }
}

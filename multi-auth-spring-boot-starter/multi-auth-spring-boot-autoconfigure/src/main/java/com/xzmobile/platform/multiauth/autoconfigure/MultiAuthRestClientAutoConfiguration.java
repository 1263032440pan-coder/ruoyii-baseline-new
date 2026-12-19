package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

/**
 * Aspect 4 auto-configuration: encapsulated outbound {@link MultiAuthHttpExecutor} and audit interceptor.
 * Never registers a raw {@link RestClient} bean in the host application context.
 */
@AutoConfiguration(after = MultiAuthAutoConfiguration.class)
@ConditionalOnClass(RestClient.class)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthRestClientAutoConfiguration {

    @Bean(name = "multiAuthOutboundAuditInterceptor")
    @ConditionalOnMissingBean(OutboundAuditClientInterceptor.class)
    public OutboundAuditClientInterceptor multiAuthOutboundAuditInterceptor(
            ApplicationEventPublisher eventPublisher) {
        return new OutboundAuditClientInterceptor(eventPublisher);
    }

    @Bean(name = "multiAuthHttpExecutor")
    @ConditionalOnMissingBean(MultiAuthHttpExecutor.class)
    public MultiAuthHttpExecutor multiAuthHttpExecutor(
            OutboundAuditClientInterceptor auditInterceptor,
            MultiAuthProperties properties) {
        return new MultiAuthHttpExecutor(auditInterceptor, properties);
    }
}

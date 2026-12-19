package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.channel.sms.AliyunSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.CmccMasSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.HttpTemplateSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.RoutingSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.SmsSenderStrategy;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Auto-configuration for built-in pure-JDK 17 multi-vendor SMS senders
 * ({@code cmcc-mas}, {@code aliyun}, {@code http}) and {@link RoutingSmsSender}.
 * Takes precedence over {@link MultiAuthMockSmsAutoConfiguration} while still yielding
 * to any host-provided {@link SmsSender} bean.
 */
@AutoConfiguration(
        after = {
                MultiAuthAutoConfiguration.class,
                MultiAuthRestClientAutoConfiguration.class
        },
        before = {
                MultiAuthMockSmsAutoConfiguration.class,
                MultiAuthSmsAutoConfiguration.class
        }
)
@ConditionalOnClass(RestClient.class)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(MultiAuthHttpExecutor.class)
@Conditional(MultiAuthNativeSmsAutoConfiguration.NativeSmsProviderCondition.class)
public class MultiAuthNativeSmsAutoConfiguration {

    @Bean(name = "multiAuthCmccMasSmsSender")
    @ConditionalOnMissingBean({SmsSender.class, CmccMasSmsSender.class})
    public CmccMasSmsSender multiAuthCmccMasSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties) {
        return new CmccMasSmsSender(httpExecutor, properties);
    }

    @Bean(name = "multiAuthAliyunSmsSender")
    @ConditionalOnMissingBean({SmsSender.class, AliyunSmsSender.class})
    public AliyunSmsSender multiAuthAliyunSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties) {
        return new AliyunSmsSender(httpExecutor, properties);
    }

    @Bean(name = "multiAuthHttpTemplateSmsSender")
    @ConditionalOnMissingBean({SmsSender.class, HttpTemplateSmsSender.class})
    public HttpTemplateSmsSender multiAuthHttpTemplateSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties) {
        return new HttpTemplateSmsSender(httpExecutor, properties);
    }

    @Bean(name = "multiAuthRoutingSmsSender")
    @ConditionalOnMissingBean(SmsSender.class)
    public RoutingSmsSender multiAuthRoutingSmsSender(
            MultiAuthProperties properties,
            List<SmsSenderStrategy> strategies) {
        return new RoutingSmsSender(properties, strategies);
    }

    static class NativeSmsProviderCondition extends SpringBootCondition {

        @Override
        public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
            MultiAuthProperties.SmsProperties sms = Binder.get(context.getEnvironment())
                    .bind("multi-auth.channels.sms", MultiAuthProperties.SmsProperties.class)
                    .orElse(null);
            if (sms == null || !sms.isEnabled()) {
                return ConditionOutcome.noMatch("multi-auth.channels.sms is absent or disabled");
            }
            if (isRealProvider(sms.getProvider())
                    || (sms.getHttp() != null && sms.getHttp().isEnabled())) {
                return ConditionOutcome.match("Global native SMS provider configured");
            }
            Map<String, MultiAuthProperties.SmsChannelProperties> apps = sms.getApps();
            if (apps != null) {
                for (MultiAuthProperties.SmsChannelProperties app : apps.values()) {
                    if (app != null && app.isEnabled() && (isRealProvider(app.getProvider())
                            || (app.getHttp() != null && app.getHttp().isEnabled()))) {
                        return ConditionOutcome.match("Per-appKey native SMS provider configured");
                    }
                }
            }
            return ConditionOutcome.noMatch("No native SMS provider configured");
        }

        private static boolean isRealProvider(String provider) {
            return StringUtils.hasText(provider) && !"mock".equalsIgnoreCase(provider.trim());
        }
    }
}

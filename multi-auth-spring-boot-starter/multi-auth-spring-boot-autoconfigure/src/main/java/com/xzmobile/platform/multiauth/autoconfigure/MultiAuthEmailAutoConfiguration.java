package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.channel.email.EmailAuthAdapter;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Incremental auto-configuration registering {@link EmailAuthAdapter} only when
 * {@code JavaMailSender} is on the classpath and a {@link JavaMailSender} bean is present.
 */
@AutoConfiguration(
        after = {MultiAuthAutoConfiguration.class, MultiAuthRedisAutoConfiguration.class},
        before = MultiAuthCoreAutoConfiguration.class,
        afterName = "org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration"
)
@ConditionalOnClass(name = "org.springframework.mail.javamail.JavaMailSender")
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthEmailAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(JavaMailSender.class)
    @ConditionalOnBean({AuthStateStore.class, JavaMailSender.class})
    static class EmailAdapterConfiguration {

        @Bean(name = "multiAuthEmailAuthAdapter")
        @ConditionalOnMissingBean(EmailAuthAdapter.class)
        EmailAuthAdapter multiAuthEmailAuthAdapter(
                AuthStateStore stateStore,
                JavaMailSender javaMailSender,
                MultiAuthProperties properties) {
            return new EmailAuthAdapter(stateStore, javaMailSender, properties);
        }
    }
}

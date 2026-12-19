package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.channel.sms.MockSmsSender;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;

/**
 * Optional development-only auto-configuration registering {@link MockSmsSender} when
 * {@code multi-auth.channels.sms.mock-enabled=true} or {@code multi-auth.channels.sms.provider=mock}
 * and no host or native {@link SmsSender} bean is supplied.
 */
@AutoConfiguration(
        after = {
                MultiAuthAutoConfiguration.class,
                MultiAuthNativeSmsAutoConfiguration.class
        },
        before = MultiAuthSmsAutoConfiguration.class
)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MultiAuthMockSmsAutoConfiguration {

    @Bean(name = "multiAuthMockSmsSender")
    @ConditionalOnMissingBean(SmsSender.class)
    @Conditional(MockSmsEnabledCondition.class)
    public SmsSender multiAuthMockSmsSender(MultiAuthProperties properties) {
        return new MockSmsSender(properties);
    }

    static class MockSmsEnabledCondition extends AnyNestedCondition {

        MockSmsEnabledCondition() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        @ConditionalOnProperty(prefix = "multi-auth.channels.sms", name = "mock-enabled", havingValue = "true")
        static class MockEnabledTrue {
        }

        @ConditionalOnProperty(prefix = "multi-auth.channels.sms", name = "provider", havingValue = "mock")
        static class ProviderMock {
        }
    }
}

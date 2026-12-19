package com.xzmobile.platform.multiauth.autoconfigure;

import com.xzmobile.platform.multiauth.channel.sms.SmsAuthAdapter;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Incremental auto-configuration registering {@link SmsAuthAdapter} whenever an {@link SmsSender}
 * bean (either host-provided or {@code MockSmsSender}) is present.
 */
@AutoConfiguration(
        after = {
                MultiAuthAutoConfiguration.class,
                MultiAuthRedisAutoConfiguration.class,
                MultiAuthMockSmsAutoConfiguration.class
        },
        before = MultiAuthCoreAutoConfiguration.class
)
@ConditionalOnProperty(prefix = "multi-auth", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean({AuthStateStore.class, SmsSender.class})
public class MultiAuthSmsAutoConfiguration {

    @Bean(name = "multiAuthSmsAuthAdapter")
    @ConditionalOnMissingBean(SmsAuthAdapter.class)
    public SmsAuthAdapter multiAuthSmsAuthAdapter(
            AuthStateStore stateStore,
            SmsSender smsSender,
            MultiAuthProperties properties) {
        return new SmsAuthAdapter(stateStore, smsSender, properties);
    }
}

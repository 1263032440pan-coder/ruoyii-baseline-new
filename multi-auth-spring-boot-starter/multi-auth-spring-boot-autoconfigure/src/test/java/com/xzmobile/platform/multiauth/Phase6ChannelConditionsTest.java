package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthCoreAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthEmailAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthMockSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.channel.email.EmailAuthAdapter;
import com.xzmobile.platform.multiauth.channel.password.PasswordAuthAdapter;
import com.xzmobile.platform.multiauth.channel.sms.MockSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.SmsAuthAdapter;
import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.testhost.DummyTokenIssuer;
import com.xzmobile.platform.multiauth.testhost.FakePasswordAuthenticator;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Conditional auto-configuration & silent back-off tests for Phase 6 SMS and Email channels.
 */
class Phase6ChannelConditionsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(MinimalHostSpiConfig.class)
            .withConfiguration(AutoConfigurations.of(
                    MultiAuthAutoConfiguration.class,
                    MultiAuthMockSmsAutoConfiguration.class,
                    MultiAuthSmsAutoConfiguration.class,
                    MultiAuthEmailAutoConfiguration.class,
                    MultiAuthCoreAutoConfiguration.class
            ));

    @Test
    void shouldSilentlyBackOffSmsAndEmailWhenSendersAbsent() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(MultiAuthOperations.class);
            assertThat(context).hasSingleBean(PasswordAuthAdapter.class);
            assertThat(context).doesNotHaveBean(SmsSender.class);
            assertThat(context).doesNotHaveBean(SmsAuthAdapter.class);
            assertThat(context).doesNotHaveBean(EmailAuthAdapter.class);
        });
    }

    @Test
    void shouldNotFailWhenJavaMailSenderClassNotOnClasspath() {
        contextRunner
                .withClassLoader(new FilteredClassLoader(JavaMailSender.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(MultiAuthOperations.class);
                    assertThat(context).doesNotHaveBean(MultiAuthEmailAutoConfiguration.class);
                    assertThat(context).doesNotHaveBean(EmailAuthAdapter.class);
                });
    }

    @Test
    void shouldActivateMockSmsSenderWhenMockEnabledAndSendChallenge() {
        contextRunner
                .withPropertyValues(
                        "multi-auth.channels.sms.mock-enabled=true",
                        "multi-auth.channels.sms.sign-name=XZPlatform",
                        "multi-auth.channels.sms.template-code=SMS_1001"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(SmsSender.class);
                    assertThat(context.getBean(SmsSender.class)).isInstanceOf(MockSmsSender.class);
                    assertThat(context).hasSingleBean(SmsAuthAdapter.class);

                    MultiAuthOperations operations = context.getBean(MultiAuthOperations.class);
                    ChallengeSendRequest request = new ChallengeSendRequest();
                    request.setChannel("sms");
                    request.setTarget("13800138000");
                    operations.sendChallenge(request, AuthContext.empty());
                });
    }

    @Test
    void shouldBackOffMockSmsSenderWhenHostProvidesCustomSmsSender() {
        contextRunner
                .withUserConfiguration(CustomSmsSenderConfig.class)
                .withPropertyValues("multi-auth.channels.sms.mock-enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(SmsSender.class);
                    assertThat(context).doesNotHaveBean("multiAuthMockSmsSender");
                    assertThat(context.getBean(SmsSender.class)).isNotInstanceOf(MockSmsSender.class);
                    assertThat(context).hasSingleBean(SmsAuthAdapter.class);
                });
    }

    @Test
    void shouldActivateEmailAdapterWhenJavaMailSenderBeanPresent() {
        contextRunner
                .withUserConfiguration(MockMailSenderConfig.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(EmailAuthAdapter.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class MinimalHostSpiConfig {

        @Bean
        InMemoryUserResolver userResolver() {
            return new InMemoryUserResolver();
        }

        @Bean
        AuthTokenIssuer<TestUser, String> tokenIssuer() {
            return new DummyTokenIssuer();
        }

        @Bean
        PasswordAuthenticator<TestUser> passwordAuthenticator(AuthUserResolver<TestUser> userResolver) {
            return new FakePasswordAuthenticator((InMemoryUserResolver) userResolver);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomSmsSenderConfig {

        @Bean
        SmsSender customSmsSender() {
            AtomicReference<String> lastCode = new AtomicReference<>();
            return (appKey, phone, code, scene) -> lastCode.set(code);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class MockMailSenderConfig {

        @Bean
        JavaMailSender javaMailSender() {
            return Mockito.mock(JavaMailSender.class);
        }
    }
}

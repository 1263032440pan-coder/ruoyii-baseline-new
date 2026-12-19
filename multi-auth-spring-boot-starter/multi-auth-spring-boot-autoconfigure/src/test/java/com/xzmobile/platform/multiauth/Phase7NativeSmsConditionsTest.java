package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthCoreAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthMockSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthNativeSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthRestClientAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.channel.sms.AliyunSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.CmccMasSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.HttpTemplateSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.MockSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.RoutingSmsSender;
import com.xzmobile.platform.multiauth.channel.sms.SmsAuthAdapter;
import com.xzmobile.platform.multiauth.channel.sms.SmsSenderStrategy;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.testhost.DummyTokenIssuer;
import com.xzmobile.platform.multiauth.testhost.FakePasswordAuthenticator;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Conditional auto-configuration priority and per-appKey routing tests for Phase 7 native SMS.
 */
class Phase7NativeSmsConditionsTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(MinimalHostSpiConfig.class)
            .withConfiguration(AutoConfigurations.of(
                    MultiAuthAutoConfiguration.class,
                    MultiAuthRestClientAutoConfiguration.class,
                    MultiAuthNativeSmsAutoConfiguration.class,
                    MultiAuthMockSmsAutoConfiguration.class,
                    MultiAuthSmsAutoConfiguration.class,
                    MultiAuthCoreAutoConfiguration.class
            ));

    @Test
    void shouldBackOffSilentlyWhenNoProviderAndMockDisabled() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(SmsSender.class);
            assertThat(context).doesNotHaveBean(SmsSenderStrategy.class);
            assertThat(context).doesNotHaveBean(SmsAuthAdapter.class);
        });
    }

    @Test
    void shouldActivateMockSmsSenderForLegacyMockEnabledOrProviderMock() {
        contextRunner
                .withPropertyValues("multi-auth.channels.sms.mock-enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(SmsSender.class);
                    assertThat(context.getBean(SmsSender.class)).isInstanceOf(MockSmsSender.class);
                    assertThat(context).doesNotHaveBean(RoutingSmsSender.class);
                    assertThat(context).hasSingleBean(SmsAuthAdapter.class);
                });

        contextRunner
                .withPropertyValues("multi-auth.channels.sms.provider=mock")
                .run(context -> {
                    assertThat(context).hasSingleBean(SmsSender.class);
                    assertThat(context.getBean(SmsSender.class)).isInstanceOf(MockSmsSender.class);
                    assertThat(context).doesNotHaveBean(RoutingSmsSender.class);
                    assertThat(context).hasSingleBean(SmsAuthAdapter.class);
                });
    }

    @Test
    void shouldPreferRoutingSmsSenderOverMockWhenRealProviderConfigured() {
        for (String prop : new String[]{
                "multi-auth.channels.sms.provider=cmcc-mas",
                "multi-auth.channels.sms.provider=aliyun",
                "multi-auth.channels.sms.provider=http",
                "multi-auth.channels.sms.http.enabled=true"
        }) {
            contextRunner
                    .withPropertyValues(prop, "multi-auth.channels.sms.mock-enabled=true")
                    .run(context -> {
                        assertThat(context).hasSingleBean(SmsSender.class);
                        assertThat(context.getBean(SmsSender.class)).isInstanceOf(RoutingSmsSender.class);
                        assertThat(context).doesNotHaveBean("multiAuthMockSmsSender");
                        assertThat(context).hasSingleBean(CmccMasSmsSender.class);
                        assertThat(context).hasSingleBean(AliyunSmsSender.class);
                        assertThat(context).hasSingleBean(HttpTemplateSmsSender.class);
                        assertThat(context).hasSingleBean(SmsAuthAdapter.class);
                    });
        }
    }

    @Test
    void shouldGiveCustomHostSmsSenderHighestPriorityOverNativeAndMock() {
        contextRunner
                .withUserConfiguration(CustomSmsSenderConfig.class)
                .withPropertyValues(
                        "multi-auth.channels.sms.provider=aliyun",
                        "multi-auth.channels.sms.mock-enabled=true"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(SmsSender.class);
                    assertThat(context.getBean(SmsSender.class)).isNotInstanceOf(RoutingSmsSender.class);
                    assertThat(context.getBean(SmsSender.class)).isNotInstanceOf(MockSmsSender.class);
                    assertThat(context).doesNotHaveBean(SmsSenderStrategy.class);
                    assertThat(context).hasSingleBean(SmsAuthAdapter.class);
                });
    }

    @Test
    void shouldRoutePerAppKeyIndependentlyWithoutInterference() {
        contextRunner
                .withUserConfiguration(MockHttpExecutorConfig.class)
                .withPropertyValues(
                        "multi-auth.channels.sms.provider=cmcc-mas",
                        "multi-auth.channels.sms.cmcc-mas.endpoint=https://112.35.1.155:1992/sms/tmpsubmit",
                        "multi-auth.channels.sms.cmcc-mas.ec-name=MyCorp",
                        "multi-auth.channels.sms.cmcc-mas.ap-id=ap1",
                        "multi-auth.channels.sms.cmcc-mas.secret-key=sk1",
                        "multi-auth.channels.sms.cmcc-mas.sign=S1",
                        "multi-auth.channels.sms.cmcc-mas.template-id=T1",
                        "multi-auth.channels.sms.apps.marketing.provider=http",
                        "multi-auth.channels.sms.apps.marketing.http.method=POST",
                        "multi-auth.channels.sms.apps.marketing.http.url=https://push.spug.cc/send/mkt",
                        "multi-auth.channels.sms.apps.marketing.http.body-template={\"code\":\"{code}\"}",
                        "multi-auth.channels.sms.apps.marketing.http.success-json-path=code",
                        "multi-auth.channels.sms.apps.marketing.http.success-expected-value=200",
                        "multi-auth.channels.sms.apps.dev.provider=mock"
                )
                .run(context -> {
                    RoutingSmsSender router = context.getBean(RoutingSmsSender.class);
                    assertThat(router.resolveProvider("default")).isEqualTo("cmcc-mas");
                    assertThat(router.resolveProvider("marketing")).isEqualTo("http");
                    assertThat(router.resolveProvider("dev")).isEqualTo("mock");

                    MockRestServiceServer mockServer = context.getBean(MockRestServiceServer.class);
                    mockServer.expect(requestTo("https://112.35.1.155:1992/sms/tmpsubmit"))
                            .andExpect(method(HttpMethod.POST))
                            .andRespond(withSuccess("{\"rspcod\":\"success\",\"success\":true}", MediaType.APPLICATION_JSON));
                    mockServer.expect(requestTo("https://push.spug.cc/send/mkt"))
                            .andExpect(method(HttpMethod.POST))
                            .andRespond(withSuccess("{\"code\":200}", MediaType.APPLICATION_JSON));

                    SmsSender smsSender = context.getBean(SmsSender.class);
                    smsSender.send("default", "13800138000", "111222", "login");
                    smsSender.send("marketing", "13800138001", "333444", "login");
                    smsSender.send("dev", "13800138002", "555666", "login");

                    mockServer.verify();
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
            AtomicInteger count = new AtomicInteger();
            return (appKey, phone, code, scene) -> count.incrementAndGet();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class MockHttpExecutorConfig {

        @Bean
        RestClient.Builder testRestClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        MockRestServiceServer mockRestServiceServer(RestClient.Builder testRestClientBuilder) {
            return MockRestServiceServer.bindTo(testRestClientBuilder).build();
        }

        @Bean
        MultiAuthHttpExecutor multiAuthHttpExecutor(
                RestClient.Builder testRestClientBuilder,
                OutboundAuditClientInterceptor auditInterceptor,
                MockRestServiceServer mockRestServiceServer) {
            return new MultiAuthHttpExecutor(testRestClientBuilder, auditInterceptor);
        }
    }
}

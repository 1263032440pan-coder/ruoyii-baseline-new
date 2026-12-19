package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.ChallengeVerifyResult;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import com.xzmobile.platform.multiauth.state.OAuthStatePayload;
import com.xzmobile.platform.multiauth.state.RateLimitResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for Aspect 0 {@link MultiAuthAutoConfiguration} and {@link MultiAuthProperties}.
 */
class MultiAuthAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MultiAuthAutoConfiguration.class));

    @Test
    void shouldBindDefaultPropertiesAndRegisterDefaultStateStore() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(MultiAuthAutoConfiguration.class);
            assertThat(context).hasSingleBean(MultiAuthProperties.class);
            assertThat(context).hasSingleBean(AuthStateStore.class);
            assertThat(context).hasBean("multiAuthStateStore");
            assertThat(context.getBean(AuthStateStore.class)).isInstanceOf(InMemoryAuthStateStore.class);

            MultiAuthProperties props = context.getBean(MultiAuthProperties.class);
            assertThat(props.isEnabled()).isTrue();
            assertThat(props.isAutoRegister()).isTrue();
            assertThat(props.getWeb().isEnabled()).isTrue();
            assertThat(props.getWeb().getBasePath()).isEqualTo("/auth");
            assertThat(props.getSecurity().getKeyPrefix()).isEqualTo("multi_auth:");
            assertThat(props.getSecurity().getCodeTtlSeconds()).isEqualTo(300L);
            assertThat(props.getSecurity().getCodeLength()).isEqualTo(6);
            assertThat(props.getSecurity().getMaxVerifyAttempts()).isEqualTo(5);
            assertThat(props.getSecurity().getCooldownSeconds()).isEqualTo(60L);
            assertThat(props.getSecurity().getDailyLimitPerTarget()).isEqualTo(10);
            assertThat(props.getSecurity().getDailyLimitPerIp()).isEqualTo(50);
            assertThat(props.getSecurity().isReplayEnabled()).isTrue();
            assertThat(props.getSecurity().getReplayWindowSeconds()).isEqualTo(60L);
            assertThat(props.getHttp().getConnectTimeoutMs()).isEqualTo(5000);
            assertThat(props.getHttp().getReadTimeoutMs()).isEqualTo(10000);
        });
    }

    @Test
    void shouldBackOffCompletelyWhenMultiAuthDisabled() {
        contextRunner
                .withPropertyValues("multi-auth.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(MultiAuthAutoConfiguration.class);
                    assertThat(context).doesNotHaveBean(MultiAuthProperties.class);
                    assertThat(context).doesNotHaveBean(AuthStateStore.class);
                });
    }

    @Test
    void shouldRespectHostCustomAuthStateStoreBean() {
        contextRunner
                .withUserConfiguration(CustomStateStoreConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(AuthStateStore.class);
                    assertThat(context).hasBean("customAuthStateStore");
                    assertThat(context).doesNotHaveBean("multiAuthStateStore");
                    assertThat(context.getBean(AuthStateStore.class))
                            .isInstanceOf(CustomAuthStateStore.class);
                });
    }

    @Test
    void shouldBindMultiAppKeyChannelProperties() {
        contextRunner
                .withPropertyValues(
                        "multi-auth.auto-register=false",
                        "multi-auth.web.enabled=false",
                        "multi-auth.web.base-path=/custom-auth",
                        "multi-auth.channels.password.default.enabled=true",
                        "multi-auth.channels.wechat-mp.default.enabled=true",
                        "multi-auth.channels.wechat-mp.default.app-id=wx-test-app",
                        "multi-auth.channels.wechat-mp.default.app-secret=wx-test-secret",
                        "multi-auth.channels.wechat-mp.default.redirect-uri=http://127.0.0.1:46298/auth/callback/wechat-mp",
                        "multi-auth.channels.wechat-mp.tenant2.enabled=false",
                        "multi-auth.channels.wechat-mp.tenant2.app-id=wx-tenant2")
                .run(context -> {
                    MultiAuthProperties props = context.getBean(MultiAuthProperties.class);
                    assertThat(props.isAutoRegister()).isFalse();
                    assertThat(props.getWeb().isEnabled()).isFalse();
                    assertThat(props.getWeb().getBasePath()).isEqualTo("/custom-auth");
                    assertThat(props.getChannels().getPassword()).containsKey("default");
                    assertThat(props.getChannels().getPassword().get("default").isEnabled()).isTrue();
                    assertThat(props.getChannels().getWechatMp()).containsKeys("default", "tenant2");
                    assertThat(props.getChannels().getWechatMp().get("default").isEnabled()).isTrue();
                    assertThat(props.getChannels().getWechatMp().get("default").getAppId()).isEqualTo("wx-test-app");
                    assertThat(props.getChannels().getWechatMp().get("default").getScope()).isEqualTo("snsapi_userinfo");
                    assertThat(props.getChannels().getWechatMp().get("tenant2").isEnabled()).isFalse();
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomStateStoreConfiguration {

        @Bean
        AuthStateStore customAuthStateStore() {
            return new CustomAuthStateStore();
        }
    }

    static class CustomAuthStateStore implements AuthStateStore {

        @Override
        public void saveChallengeCode(String channel, String scene, String target, String code, Duration ttl) {
        }

        @Override
        public ChallengeVerifyResult verifyAndConsumeChallengeCode(
                String channel, String scene, String target, String inputCode, int maxAttempts) {
            return ChallengeVerifyResult.EXPIRED;
        }

        @Override
        public void saveOAuthState(String state, OAuthStatePayload payload, Duration ttl) {
        }

        @Override
        public Optional<OAuthStatePayload> consumeOAuthState(String state) {
            return Optional.empty();
        }

        @Override
        public void savePendingIdentity(String pendingToken, AuthIdentity identity, Duration ttl) {
        }

        @Override
        public Optional<AuthIdentity> consumePendingIdentity(String pendingToken) {
            return Optional.empty();
        }

        @Override
        public boolean markNonceIfAbsent(String nonce, Duration ttl) {
            return true;
        }

        @Override
        public Optional<String> tryAcquireRegisterLock(String channel, String principalId, Duration ttl) {
            return Optional.of("custom-lock");
        }

        @Override
        public void releaseRegisterLock(String channel, String principalId, String lockToken) {
        }

        @Override
        public RateLimitResult checkAndRecordRateLimit(
                String channel, String target, String clientIp, Duration cooldown, int dailyLimitPerTarget, int dailyLimitPerIp) {
            return RateLimitResult.ALLOWED;
        }
    }
}

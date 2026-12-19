package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSecurityAutoConfiguration;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.security.AuthRateLimit;
import com.xzmobile.platform.multiauth.security.AuthRateLimitAspect;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for Aspect 1 ({@link AuthRateLimit} AOP): cooldown, daily target limit, and daily IP limit.
 */
class AuthRateLimitAspectTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    AopAutoConfiguration.class,
                    MultiAuthAutoConfiguration.class,
                    MultiAuthSecurityAutoConfiguration.class))
            .withUserConfiguration(RateLimitedTestConfig.class);

    @Test
    void shouldEnforceCooldownDailyTargetAndIpLimits() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(AuthRateLimitAspect.class);
            SampleChallengeSender sender = context.getBean(SampleChallengeSender.class);

            // 1. Default 60s cooldown: 1st passes, 2nd fails
            ChallengeSendRequest req1 = new ChallengeSendRequest();
            req1.setChannel("sms");
            req1.setTarget("13800138001");
            AuthContext ctx1 = AuthContext.builder().clientIp("10.0.0.1").build();

            sender.sendWithDefaultCooldown(req1, ctx1);
            assertThatThrownBy(() -> sender.sendWithDefaultCooldown(req1, ctx1))
                    .isInstanceOf(MultiAuthException.class)
                    .extracting("errorCode")
                    .isEqualTo(AuthErrorCode.RATE_LIMITED);

            // 2. Daily target limit = 2 (cooldown = 0)
            ChallengeSendRequest req2 = new ChallengeSendRequest();
            req2.setChannel("email");
            req2.setTarget("user@example.com");
            AuthContext ctx2 = AuthContext.builder().clientIp("10.0.0.2").build();

            sender.sendWithTargetDailyCap(req2, ctx2);
            sender.sendWithTargetDailyCap(req2, ctx2);
            assertThatThrownBy(() -> sender.sendWithTargetDailyCap(req2, ctx2))
                    .isInstanceOf(MultiAuthException.class)
                    .extracting("errorCode")
                    .isEqualTo(AuthErrorCode.RATE_LIMITED);

            // 3. Daily IP limit = 2 across distinct targets
            ChallengeSendRequest req3a = new ChallengeSendRequest();
            req3a.setChannel("sms");
            req3a.setTarget("13800138010");
            ChallengeSendRequest req3b = new ChallengeSendRequest();
            req3b.setChannel("sms");
            req3b.setTarget("13800138011");
            ChallengeSendRequest req3c = new ChallengeSendRequest();
            req3c.setChannel("sms");
            req3c.setTarget("13800138012");
            AuthContext sharedIpCtx = AuthContext.builder().clientIp("192.168.1.99").build();

            sender.sendWithIpDailyCap(req3a, sharedIpCtx);
            sender.sendWithIpDailyCap(req3b, sharedIpCtx);
            assertThatThrownBy(() -> sender.sendWithIpDailyCap(req3c, sharedIpCtx))
                    .isInstanceOf(MultiAuthException.class)
                    .extracting("errorCode")
                    .isEqualTo(AuthErrorCode.RATE_LIMITED);
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class RateLimitedTestConfig {

        @Bean
        SampleChallengeSender sampleChallengeSender() {
            return new SampleChallengeSender();
        }
    }

    static class SampleChallengeSender {

        @AuthRateLimit
        public void sendWithDefaultCooldown(ChallengeSendRequest request, AuthContext context) {
        }

        @AuthRateLimit(cooldownSeconds = 0, dailyLimitPerTarget = 2, dailyLimitPerIp = 50)
        public void sendWithTargetDailyCap(ChallengeSendRequest request, AuthContext context) {
        }

        @AuthRateLimit(cooldownSeconds = 0, dailyLimitPerTarget = 50, dailyLimitPerIp = 2)
        public void sendWithIpDailyCap(ChallengeSendRequest request, AuthContext context) {
        }
    }
}

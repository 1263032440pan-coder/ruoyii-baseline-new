package com.xzmobile.platform.multiauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.RedisAuthStateStore;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestHostApplication;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 6 v1.1 OCP acceptance tests: verifies SMS & Email verification code channels
 * work end-to-end through {@code MultiAuthController} -> {@code AuthRateLimitAspect}
 * -> {@code MultiAuthService} -> {@code RedisAuthStateStore} with zero changes to core/aspects.
 */
@SpringBootTest(
        classes = {TestHostApplication.class, Phase6SmsAndEmailOcpTest.Phase6ChannelsTestConfig.class},
        properties = {
                "spring.data.redis.host=127.0.0.1",
                "spring.data.redis.port=6379",
                "spring.data.redis.database=15",
                "multi-auth.security.key-prefix=multi_auth_phase6_test:",
                "multi-auth.security.cooldown-seconds=60",
                "multi-auth.security.max-verify-attempts=5",
                "multi-auth.channels.email.from=noreply@xzmobile.test",
                "multi-auth.channels.email.subject=XZ Auth Code",
                "multi-auth.channels.email.content-template=Code is {code}, valid for {ttlMinutes}m."
        }
)
@AutoConfigureMockMvc
class Phase6SmsAndEmailOcpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger NONCE_SEQ = new AtomicInteger(1);
    private static final String TEST_PREFIX = "multi_auth_phase6_test:";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private AuthStateStore stateStore;

    @Autowired
    private InMemoryUserResolver userResolver;

    @Autowired
    private MultiAuthProperties properties;

    @Autowired
    private CapturingSmsSender capturingSmsSender;

    @Autowired
    private JavaMailSender javaMailSender;

    @BeforeEach
    void setUp() {
        cleanTestRedisKeys();
        userResolver.clear();
        properties.setAutoRegister(true);
        capturingSmsSender.clear();
        Mockito.reset(javaMailSender);
    }

    @AfterEach
    void tearDown() {
        cleanTestRedisKeys();
    }

    @Test
    void smsRateLimitMaxAttemptsDestroyAndAutoRegisterEndToEnd() throws Exception {
        assertThat(stateStore).isInstanceOf(RedisAuthStateStore.class);

        // 0. Invalid phone number rejected
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 1. Send SMS code to 13800138000
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13800138000\"}"))
                .andExpect(status().isOk());

        assertThat(capturingSmsSender.records()).hasSize(1);
        SmsRecord record1 = capturingSmsSender.records().get(0);
        assertThat(record1.phone()).isEqualTo("13800138000");
        assertThat(record1.code()).matches("\\d{6}");

        // 2. Immediate resend hits 60s Redis cooldown rate limit (Aspect 1)
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13800138000\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // 3. Wrong code 4 times -> CHALLENGE_EXPIRED_OR_INVALID; 5th -> CHALLENGE_ATTEMPTS_EXCEEDED + destroy
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"channel\":\"sms\",\"principal\":\"13800138000\",\"credential\":\"000000\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED_OR_INVALID"));
        }

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13800138000\",\"credential\":\"000000\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CHALLENGE_ATTEMPTS_EXCEEDED"));

        // 4. Even the real code1 no longer works after destruction on 5th failure
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13800138000\",\"credential\":\"" + record1.code() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED_OR_INVALID"));

        // 5. Fresh send to 13900139000 -> login auto-registers user & issues token
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13900139000\"}"))
                .andExpect(status().isOk());

        SmsRecord record2 = capturingSmsSender.records().get(1);
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13900139000\",\"credential\":\"" + record2.code() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("sms"))
                .andExpect(jsonPath("$.token").value("token:u_1:sms"));

        assertThat(userResolver.userCount()).isEqualTo(1);
        TestUser registered = userResolver.findUser(
                AuthIdentity.builder().channel("sms").appKey("default").principalId("13900139000").build(),
                AuthContext.empty()).orElseThrow();
        assertThat(registered.getPhone()).isEqualTo("13900139000");

        // 6. Code is one-time use and cannot be replayed
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13900139000\",\"credential\":\"" + record2.code() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED_OR_INVALID"));
    }

    @Test
    void smsNeedBindBranchWhenAutoRegisterDisabled() throws Exception {
        // 1. Register an existing password user
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"password\",\"principal\":\"bob\",\"credential\":\"BobPass123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("token:u_1:password"));

        properties.setAutoRegister(false);

        // 2. Send and verify SMS code for new phone -> NEED_BIND with pendingToken
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13700137000\"}"))
                .andExpect(status().isOk());

        String code = capturingSmsSender.records().get(0).code();
        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13700137000\",\"credential\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEED_BIND_OR_PROFILE"))
                .andExpect(jsonPath("$.channel").value("sms"))
                .andExpect(jsonPath("$.pendingToken").isNotEmpty())
                .andReturn();

        JsonNode loginJson = JSON.readTree(loginResult.getResponse().getContentAsString());
        String pendingToken = loginJson.get("pendingToken").asText();

        // 3. Complete account binding -> logs into existing user u_1 without creating a second user
        mockMvc.perform(post("/auth/bind")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"pendingToken\":\"" + pendingToken + "\",\"bindChannel\":\"password\",\"principal\":\"bob\",\"credential\":\"BobPass123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("sms"))
                .andExpect(jsonPath("$.token").value("token:u_1:sms"));

        assertThat(userResolver.userCount()).isEqualTo(1);
    }

    @Test
    void emailChallengeNormalizationAndLoginEndToEnd() throws Exception {
        // 0. Invalid email rejected
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"email\",\"target\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 1. Send challenge with mixed case + surrounding whitespace -> normalized lowercase
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"email\",\"target\":\"  Alice.Test@Example.COM  \"}"))
                .andExpect(status().isOk());

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(captor.capture());

        SimpleMailMessage sent = captor.getValue();
        assertThat(sent.getFrom()).isEqualTo("noreply@xzmobile.test");
        assertThat(sent.getTo()).containsExactly("alice.test@example.com");
        assertThat(sent.getSubject()).isEqualTo("XZ Auth Code");
        assertThat(sent.getText()).matches("Code is \\d{6}, valid for 5m\\.");

        Matcher matcher = Pattern.compile("Code is (\\d{6}), valid for 5m\\.").matcher(sent.getText());
        assertThat(matcher.find()).isTrue();
        String code = matcher.group(1);

        // 2. Login with mixed-case email -> normalized to match challenge and auto-register
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"email\",\"principal\":\"ALICE.TEST@example.com\",\"credential\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("email"))
                .andExpect(jsonPath("$.token").value("token:u_1:email"));

        assertThat(userResolver.userCount()).isEqualTo(1);
        TestUser emailUser = userResolver.findUser(
                AuthIdentity.builder().channel("email").appKey("default").principalId("alice.test@example.com").build(),
                AuthContext.empty()).orElseThrow();
        assertThat(emailUser.getEmail()).isEqualTo("alice.test@example.com");
    }

    private void cleanTestRedisKeys() {
        Set<String> keys = stringRedisTemplate.keys(TEST_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
    }

    private static String nowHeader() {
        return String.valueOf(System.currentTimeMillis());
    }

    private static String nextNonce() {
        return "phase6-nonce-" + NONCE_SEQ.getAndIncrement() + "-" + System.nanoTime();
    }

    record SmsRecord(String appKey, String phone, String code, String scene) {
    }

    static class CapturingSmsSender implements SmsSender {

        private final List<SmsRecord> records = new CopyOnWriteArrayList<>();

        @Override
        public void send(String appKey, String phone, String code, String scene) {
            records.add(new SmsRecord(appKey, phone, code, scene));
        }

        List<SmsRecord> records() {
            return records;
        }

        void clear() {
            records.clear();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Phase6ChannelsTestConfig {

        @Bean
        CapturingSmsSender capturingSmsSender() {
            return new CapturingSmsSender();
        }

        @Bean
        JavaMailSender mockJavaMailSender() {
            return Mockito.mock(JavaMailSender.class);
        }
    }
}

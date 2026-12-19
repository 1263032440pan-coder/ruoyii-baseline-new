package com.xzmobile.platform.multiauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.MultiAuthOutboundHttpEvent;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.RedisAuthStateStore;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestHostApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 v1.2 end-to-end integration tests verifying all 5 zero-code SMS configurations
 * ({@code cmcc-mas}, {@code aliyun}, Spug, APISpace, Juhe) through {@code MultiAuthController},
 * {@code AuthRateLimitAspect}, {@code RoutingSmsSender}, {@code MultiAuthHttpExecutor},
 * and {@code RedisAuthStateStore}.
 */
@SpringBootTest(
        classes = {TestHostApplication.class, Phase7NativeSmsEndToEndTest.MockOutboundHttpConfig.class},
        properties = {
                "spring.data.redis.host=127.0.0.1",
                "spring.data.redis.port=6379",
                "spring.data.redis.database=15",
                "multi-auth.security.key-prefix=multi_auth_phase7_test:",
                "multi-auth.security.cooldown-seconds=60",
                "multi-auth.security.max-verify-attempts=5",
                // Global default: CMCC Cloud MAS
                "multi-auth.channels.sms.enabled=true",
                "multi-auth.channels.sms.provider=cmcc-mas",
                "multi-auth.channels.sms.cmcc-mas.endpoint=https://112.35.1.155:1992/sms/tmpsubmit",
                "multi-auth.channels.sms.cmcc-mas.ec-name=XZMobile",
                "multi-auth.channels.sms.cmcc-mas.ap-id=mas_ap_1",
                "multi-auth.channels.sms.cmcc-mas.secret-key=MAS_SECRET_VAL",
                "multi-auth.channels.sms.cmcc-mas.sign=MAS_SIGN",
                "multi-auth.channels.sms.cmcc-mas.template-id=MAS_TPL_1",
                // appKey = aliyunApp
                "multi-auth.channels.sms.apps.aliyunApp.provider=aliyun",
                "multi-auth.channels.sms.apps.aliyunApp.aliyun.access-key-id=ALI_AK_1",
                "multi-auth.channels.sms.apps.aliyunApp.aliyun.access-key-secret=ALI_SK_SECRET",
                "multi-auth.channels.sms.apps.aliyunApp.aliyun.sign-name=AliSign",
                "multi-auth.channels.sms.apps.aliyunApp.aliyun.template-code=SMS_ALI_1",
                // appKey = spugApp
                "multi-auth.channels.sms.apps.spugApp.provider=http",
                "multi-auth.channels.sms.apps.spugApp.http.method=POST",
                "multi-auth.channels.sms.apps.spugApp.http.url=https://push.spug.cc/send/SPUG_TPL",
                "multi-auth.channels.sms.apps.spugApp.http.content-type=application/json",
                "multi-auth.channels.sms.apps.spugApp.http.body-template={\"name\":\"登录验证码\",\"code\":\"{code}\",\"targets\":\"{phone}\"}",
                "multi-auth.channels.sms.apps.spugApp.http.success-json-path=code",
                "multi-auth.channels.sms.apps.spugApp.http.success-expected-value=200",
                // appKey = apispaceApp
                "multi-auth.channels.sms.apps.apispaceApp.provider=http",
                "multi-auth.channels.sms.apps.apispaceApp.http.method=POST",
                "multi-auth.channels.sms.apps.apispaceApp.http.url=https://eolink.o.apispace.com/sms/send",
                "multi-auth.channels.sms.apps.apispaceApp.http.content-type=application/x-www-form-urlencoded",
                "multi-auth.channels.sms.apps.apispaceApp.http.headers.X-APISpace-Token=APISPACE_SECRET_TOKEN",
                "multi-auth.channels.sms.apps.apispaceApp.http.body-template=mobile={phone}&param={code},{ttlMinutes}",
                "multi-auth.channels.sms.apps.apispaceApp.http.success-json-path=code",
                "multi-auth.channels.sms.apps.apispaceApp.http.success-expected-value=000000",
                // appKey = juheApp
                "multi-auth.channels.sms.apps.juheApp.provider=http",
                "multi-auth.channels.sms.apps.juheApp.http.method=GET",
                "multi-auth.channels.sms.apps.juheApp.http.url=https://v.juhe.cn/sms/send?mobile={phone}&tpl_id=99&vars=%23code%23%3D{code}&key=JUHE_SECRET_KEY",
                "multi-auth.channels.sms.apps.juheApp.http.success-json-path=error_code",
                "multi-auth.channels.sms.apps.juheApp.http.success-expected-value=0"
        }
)
@AutoConfigureMockMvc
class Phase7NativeSmsEndToEndTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger NONCE_SEQ = new AtomicInteger(1);
    private static final String TEST_PREFIX = "multi_auth_phase7_test:";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MockRestServiceServer mockServer;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private AuthStateStore stateStore;

    @Autowired
    private InMemoryUserResolver userResolver;

    @Autowired
    private MultiAuthProperties properties;

    @Autowired
    private OutboundEventCollector eventCollector;

    @BeforeEach
    void setUp() {
        cleanTestRedisKeys();
        userResolver.clear();
        properties.setAutoRegister(true);
        mockServer.reset();
        eventCollector.clear();
    }

    @AfterEach
    void tearDown() {
        cleanTestRedisKeys();
    }

    @Test
    void cmccMasCooldownFiveFailuresDestroyAndLoginEndToEnd() throws Exception {
        assertThat(stateStore).isInstanceOf(RedisAuthStateStore.class);

        AtomicReference<String> capturedBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://112.35.1.155:1992/sms/tmpsubmit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> capturedBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"rspcod\":\"success\",\"success\":true}", MediaType.APPLICATION_JSON));

        // 1. Send via default (cmcc-mas)
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13800138001\"}"))
                .andExpect(status().isOk());
        mockServer.verify();

        String decodedJson = new String(Base64.getDecoder().decode(capturedBody.get()), StandardCharsets.UTF_8);
        JsonNode payload = JSON.readTree(decodedJson);
        String code1 = JSON.readTree(payload.get("params").asText()).get(0).asText();
        assertThat(code1).matches("\\d{6}");

        // 2. Immediate resend hits 60s Redis cooldown
        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13800138001\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // 3. 5 wrong attempts destroy the challenge code
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"channel\":\"sms\",\"principal\":\"13800138001\",\"credential\":\"000000\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED_OR_INVALID"));
        }
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13800138001\",\"credential\":\"000000\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CHALLENGE_ATTEMPTS_EXCEEDED"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13800138001\",\"credential\":\"" + code1 + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHALLENGE_EXPIRED_OR_INVALID"));

        // 4. Fresh phone succeeds end-to-end
        mockServer.reset();
        capturedBody.set(null);
        mockServer.expect(requestTo("https://112.35.1.155:1992/sms/tmpsubmit"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> capturedBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"rspcod\":\"success\",\"success\":true}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"target\":\"13800138002\"}"))
                .andExpect(status().isOk());
        mockServer.verify();

        String code2 = JSON.readTree(JSON.readTree(new String(Base64.getDecoder().decode(capturedBody.get()), StandardCharsets.UTF_8))
                .get("params").asText()).get(0).asText();

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"principal\":\"13800138002\",\"credential\":\"" + code2 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("sms"))
                .andExpect(jsonPath("$.token").value("token:u_1:sms"));
    }

    @Test
    void aliyunSpugApispaceAndJuheEndToEndFlowAndAuditMasking() throws Exception {
        // 1. Aliyun
        AtomicReference<String> aliyunUri = new AtomicReference<>();
        mockServer.expect(method(HttpMethod.POST))
                .andExpect(header("x-acs-action", "SendSms"))
                .andExpect(request -> aliyunUri.set(request.getURI().toString()))
                .andRespond(withSuccess("{\"Code\":\"OK\",\"Message\":\"OK\"}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"aliyunApp\",\"target\":\"13900139001\"}"))
                .andExpect(status().isOk());
        mockServer.verify();
        String decodedAliUri = URLDecoder.decode(aliyunUri.get(), StandardCharsets.UTF_8);
        String aliyunCode = extractRegex(decodedAliUri, "\"code\":\"(\\d{6})\"");
        loginAndAssertAuthenticated("aliyunApp", "13900139001", aliyunCode);
        mockServer.reset();

        // 2. Spug (POST JSON)
        AtomicReference<String> spugBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://push.spug.cc/send/SPUG_TPL"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> spugBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"code\":200,\"msg\":\"ok\"}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"spugApp\",\"target\":\"13900139002\"}"))
                .andExpect(status().isOk());
        mockServer.verify();
        String spugCode = JSON.readTree(spugBody.get()).get("code").asText();
        loginAndAssertAuthenticated("spugApp", "13900139002", spugCode);
        mockServer.reset();

        // 3. APISpace (POST form-urlencoded)
        AtomicReference<String> apispaceBody = new AtomicReference<>();
        mockServer.expect(requestTo("https://eolink.o.apispace.com/sms/send"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-APISpace-Token", "APISPACE_SECRET_TOKEN"))
                .andExpect(request -> apispaceBody.set(((MockClientHttpRequest) request).getBodyAsString()))
                .andRespond(withSuccess("{\"code\":\"000000\",\"msg\":\"success\"}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"apispaceApp\",\"target\":\"13900139003\"}"))
                .andExpect(status().isOk());
        mockServer.verify();
        String apispaceCode = extractRegex(apispaceBody.get(), "param=(\\d{6}),5");
        loginAndAssertAuthenticated("apispaceApp", "13900139003", apispaceCode);
        mockServer.reset();

        // 4. Juhe (GET query)
        AtomicReference<String> juheUri = new AtomicReference<>();
        mockServer.expect(method(HttpMethod.GET))
                .andExpect(request -> juheUri.set(request.getURI().toString()))
                .andRespond(withSuccess("{\"error_code\":0,\"reason\":\"ok\"}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"juheApp\",\"target\":\"13900139004\"}"))
                .andExpect(status().isOk());
        mockServer.verify();
        String juheCode = extractRegex(URLDecoder.decode(juheUri.get(), StandardCharsets.UTF_8), "#code#=(\\d{6})");
        loginAndAssertAuthenticated("juheApp", "13900139004", juheCode);

        // Verify outbound audit events masked Juhe key=
        assertThat(eventCollector.events()).isNotEmpty();
        assertThat(eventCollector.events().get(eventCollector.events().size() - 1).getMaskedUrl())
                .contains("key=***")
                .doesNotContain("JUHE_SECRET_KEY");
    }

    @Test
    void vendorHttp200BusinessErrorReturnsBadGatewayThirdPartyApiError() throws Exception {
        mockServer.expect(requestTo("https://push.spug.cc/send/SPUG_TPL"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"code\":403,\"msg\":\"forbidden\"}", MediaType.APPLICATION_JSON));

        mockMvc.perform(post("/auth/challenge/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"spugApp\",\"target\":\"13900139099\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("THIRD_PARTY_API_ERROR"));

        mockServer.verify();
    }

    private void loginAndAssertAuthenticated(String appKey, String phone, String code) throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"sms\",\"appKey\":\"" + appKey + "\",\"principal\":\"" + phone + "\",\"credential\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("sms"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    private static String extractRegex(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        assertThat(matcher.find()).as("Expected pattern %s in %s", regex, text).isTrue();
        return matcher.group(1);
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
        return "phase7-nonce-" + NONCE_SEQ.getAndIncrement() + "-" + System.nanoTime();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MockOutboundHttpConfig {

        @Bean
        RestClient.Builder testRestClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        MockRestServiceServer mockRestServiceServer(RestClient.Builder testRestClientBuilder) {
            return MockRestServiceServer.bindTo(testRestClientBuilder).build();
        }

        @Bean
        @Primary
        MultiAuthHttpExecutor mockMultiAuthHttpExecutor(
                RestClient.Builder testRestClientBuilder,
                OutboundAuditClientInterceptor auditInterceptor,
                MockRestServiceServer mockRestServiceServer) {
            return new MultiAuthHttpExecutor(testRestClientBuilder, auditInterceptor);
        }

        @Bean
        OutboundEventCollector outboundEventCollector() {
            return new OutboundEventCollector();
        }
    }

    static class OutboundEventCollector {

        private final List<MultiAuthOutboundHttpEvent> captured = new CopyOnWriteArrayList<>();

        @EventListener
        public void onOutboundHttp(MultiAuthOutboundHttpEvent event) {
            captured.add(event);
        }

        List<MultiAuthOutboundHttpEvent> events() {
            return captured;
        }

        void clear() {
            captured.clear();
        }
    }
}

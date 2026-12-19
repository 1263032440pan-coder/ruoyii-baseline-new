package com.xzmobile.platform.multiauth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.MultiAuthOutboundHttpEvent;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestHostApplication;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Phase 3 end-to-end tests through {@code MultiAuthController} -> {@code MultiAuthService}
 * -> {@code AuthChannelRegistry} -> {@code PasswordAuthAdapter}/{@code WechatMpAdapter}
 * -> fake host SPIs.
 */
@SpringBootTest(
        classes = {TestHostApplication.class, Phase3EndToEndAuthTest.MockWechatHttpConfig.class},
        properties = {
                "multi-auth.channels.wechat-mp.default.enabled=true",
                "multi-auth.channels.wechat-mp.default.app-id=wx_mock_app_id",
                "multi-auth.channels.wechat-mp.default.app-secret=MOCK_WX_SECRET_999",
                "multi-auth.channels.wechat-mp.default.redirect-uri=http://127.0.0.1:46298/auth/callback/wechat-mp",
                "multi-auth.channels.wechat-mp.default.scope=snsapi_userinfo"
        }
)
@AutoConfigureMockMvc
class Phase3EndToEndAuthTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger NONCE_SEQ = new AtomicInteger(1);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MockRestServiceServer mockServer;

    @Autowired
    private InMemoryUserResolver userResolver;

    @Autowired
    private MultiAuthProperties properties;

    @Autowired
    private OutboundEventCollector eventCollector;

    @BeforeEach
    void setUp() {
        userResolver.clear();
        properties.setAutoRegister(true);
        mockServer.reset();
        eventCollector.clear();
    }

    @Test
    void passwordRegisterLoginAndInvalidCredentialsEndToEnd() throws Exception {
        // 1. Explicit registration via /auth/register
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"Pass1234!\",\"nickname\":\"Alice\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("password"))
                .andExpect(jsonPath("$.token").value("token:u_1:password"));

        // 2. Duplicate registration rejected
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"Pass1234!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 3. Valid login returns token for the same user
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"Pass1234!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.token").value("token:u_1:password"));

        // 4. Wrong password returns 401 INVALID_CREDENTIALS
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                        .content("{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"WrongPass!\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void wechatMpOAuthAutoRegisterAndExistingUserBranchesWithTextPlainResponse() throws Exception {
        // Step A: fetch authorize URL + one-time state
        MvcResult urlResult1 = mockMvc.perform(get("/auth/oauth/url").param("channel", "wechat-mp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorizeUrl").value(org.hamcrest.Matchers.containsString("open.weixin.qq.com/connect/oauth2/authorize")))
                .andExpect(jsonPath("$.state").isNotEmpty())
                .andReturn();
        String state1 = JSON.readTree(urlResult1.getResponse().getContentAsString()).get("state").asText();

        // Mock WeChat access_token + userinfo with Content-Type: text/plain
        expectWechatSuccess("mock_code_1", "oid_wx_001", "uid_wx_001", "WeChat User 1");

        // Branch 2: first login with auto-register=true creates user and issues token
        mockMvc.perform(get("/auth/callback/wechat-mp")
                        .param("code", "mock_code_1")
                        .param("state", state1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.channel").value("wechat-mp"))
                .andExpect(jsonPath("$.token").value("token:u_1:wechat-mp"));

        assertThat(userResolver.userCount()).isEqualTo(1);
        mockServer.verify();

        // Step B: existing WeChat user logs in again -> returns existing user token directly
        mockServer.reset();
        MvcResult urlResult2 = mockMvc.perform(get("/auth/oauth/url").param("channel", "wechat-mp"))
                .andExpect(status().isOk())
                .andReturn();
        String state2 = JSON.readTree(urlResult2.getResponse().getContentAsString()).get("state").asText();

        expectWechatSuccess("mock_code_2", "oid_wx_001", "uid_wx_001", "WeChat User 1");

        mockMvc.perform(get("/auth/callback/wechat-mp")
                        .param("code", "mock_code_2")
                        .param("state", state2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.token").value("token:u_1:wechat-mp"));

        assertThat(userResolver.userCount()).isEqualTo(1);
        mockServer.verify();
    }

    @Test
    void wechatMpPendingTokenBindAndProfileCompletionBranches() throws Exception {
        properties.setAutoRegister(false);
        try {
            // Prepare an existing password user 'bob' (u_1)
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"channel\":\"password\",\"principal\":\"bob\",\"credential\":\"BobPass99!\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").value("token:u_1:password"));

            // New WeChat user -> returns NEED_BIND_OR_PROFILE + pendingToken
            String stateBind = fetchOAuthState();
            expectWechatSuccess("code_bind_1", "oid_bind_001", null, "Bind Candidate");

            MvcResult callbackRes = mockMvc.perform(get("/auth/callback/wechat-mp")
                            .param("code", "code_bind_1")
                            .param("state", stateBind))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("NEED_BIND_OR_PROFILE"))
                    .andExpect(jsonPath("$.pendingToken").isNotEmpty())
                    .andExpect(jsonPath("$.pendingExpiresIn").value(300))
                    .andReturn();

            String pendingToken = JSON.readTree(callbackRes.getResponse().getContentAsString())
                    .get("pendingToken").asText();

            // Bind to existing password account 'bob' -> issues token for u_1
            mockMvc.perform(post("/auth/bind")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"pendingToken\":\"" + pendingToken
                                    + "\",\"bindChannel\":\"password\",\"principal\":\"bob\",\"credential\":\"BobPass99!\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                    .andExpect(jsonPath("$.channel").value("wechat-mp"))
                    .andExpect(jsonPath("$.token").value("token:u_1:wechat-mp"));

            // Reusing the consumed pendingToken must fail with PENDING_TOKEN_EXPIRED
            mockMvc.perform(post("/auth/bind")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"pendingToken\":\"" + pendingToken
                                    + "\",\"bindChannel\":\"password\",\"principal\":\"bob\",\"credential\":\"BobPass99!\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("PENDING_TOKEN_EXPIRED"));

            // Another new WeChat user -> profile-completion register with pendingToken
            mockServer.reset();
            String stateProfile = fetchOAuthState();
            expectWechatSuccess("code_profile_1", "oid_profile_002", null, "Profile Candidate");

            MvcResult callbackProfileRes = mockMvc.perform(get("/auth/callback/wechat-mp")
                            .param("code", "code_profile_1")
                            .param("state", stateProfile))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("NEED_BIND_OR_PROFILE"))
                    .andReturn();

            String profilePendingToken = JSON.readTree(callbackProfileRes.getResponse().getContentAsString())
                    .get("pendingToken").asText();

            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, nowHeader())
                            .header(ReplayProtectionInterceptor.HEADER_NONCE, nextNonce())
                            .content("{\"pendingToken\":\"" + profilePendingToken
                                    + "\",\"nickname\":\"Completed Nick\",\"profile\":{\"city\":\"Shanghai\"}}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                    .andExpect(jsonPath("$.token").value("token:u_2:wechat-mp"));

            TestUser createdUser = userResolver.findUser(
                    AuthIdentity.builder().channel("wechat-mp").appKey("default").principalId("oid_profile_002").build(),
                    AuthContext.empty()).orElseThrow();
            assertThat(createdUser.getNickname()).isEqualTo("Completed Nick");
            assertThat(createdUser.getProfile()).containsEntry("city", "Shanghai");
        } finally {
            properties.setAutoRegister(true);
        }
    }

    @Test
    void wechatMpErrorResponseShouldReturnThirdPartyErrorAndMaskAuditSecrets() throws Exception {
        String state = fetchOAuthState();
        String tokenUrl = "https://api.weixin.qq.com/sns/oauth2/access_token?appid=wx_mock_app_id"
                + "&secret=MOCK_WX_SECRET_999&code=BAD_CODE_40029&grant_type=authorization_code";

        mockServer.expect(requestTo(tokenUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"errcode\":40029,\"errmsg\":\"invalid code\"}", MediaType.TEXT_PLAIN));

        mockMvc.perform(get("/auth/callback/wechat-mp")
                        .param("code", "BAD_CODE_40029")
                        .param("state", state))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("THIRD_PARTY_API_ERROR"));

        mockServer.verify();
        List<MultiAuthOutboundHttpEvent> events = eventCollector.events();
        assertThat(events).hasSize(1);
        MultiAuthOutboundHttpEvent event = events.get(0);
        assertThat(event.getMaskedUrl())
                .contains("secret=***")
                .contains("code=***")
                .doesNotContain("MOCK_WX_SECRET_999")
                .doesNotContain("BAD_CODE_40029");
    }

    private String fetchOAuthState() throws Exception {
        MvcResult result = mockMvc.perform(get("/auth/oauth/url").param("channel", "wechat-mp"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = JSON.readTree(result.getResponse().getContentAsString());
        return node.get("state").asText();
    }

    private void expectWechatSuccess(String code, String openId, String unionId, String nickname) {
        String tokenUrl = "https://api.weixin.qq.com/sns/oauth2/access_token?appid=wx_mock_app_id"
                + "&secret=MOCK_WX_SECRET_999&code=" + code + "&grant_type=authorization_code";
        String accessToken = "REAL_AT_" + code;
        String tokenJson = "{\"access_token\":\"" + accessToken + "\",\"expires_in\":7200,"
                + "\"refresh_token\":\"REAL_RT_" + code + "\",\"openid\":\"" + openId + "\","
                + "\"scope\":\"snsapi_userinfo\""
                + (unionId != null ? ",\"unionid\":\"" + unionId + "\"" : "")
                + "}";
        mockServer.expect(requestTo(tokenUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(tokenJson, MediaType.TEXT_PLAIN));

        String userInfoUrl = "https://api.weixin.qq.com/sns/userinfo?access_token=" + accessToken
                + "&openid=" + openId + "&lang=zh_CN";
        String userJson = "{\"openid\":\"" + openId + "\",\"nickname\":\"" + nickname
                + "\",\"sex\":1,\"province\":\"Guangdong\",\"city\":\"Shenzhen\",\"country\":\"CN\","
                + "\"headimgurl\":\"https://wx.example.test/avatar.png\""
                + (unionId != null ? ",\"unionid\":\"" + unionId + "\"" : "")
                + "}";
        mockServer.expect(requestTo(userInfoUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(userJson, MediaType.TEXT_PLAIN));
    }

    private static String nowHeader() {
        return String.valueOf(System.currentTimeMillis());
    }

    private static String nextNonce() {
        return "e2e-nonce-" + NONCE_SEQ.getAndIncrement() + "-" + System.nanoTime();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MockWechatHttpConfig {

        @Bean
        @Primary
        AuthStateStore testInMemoryStateStore() {
            return new InMemoryAuthStateStore();
        }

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

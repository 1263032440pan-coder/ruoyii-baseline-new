package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.wechat.WechatMpAdapter;
import com.xzmobile.platform.multiauth.core.AuthChannelRegistry;
import com.xzmobile.platform.multiauth.core.MultiAuthService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.AuthResultStatus;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.state.RedisAuthStateStore;
import com.xzmobile.platform.multiauth.testhost.DummyTokenIssuer;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies {@code REQ-ASP-05}: 20 concurrent first-time WeChat logins for the same openId
 * result in strictly 1 created user record via distributed registration lock + double-check.
 */
class Phase3ConcurrentAutoRegisterTest {

    private static final String TEST_PREFIX = "multi_auth_phase3_test:";

    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redisTemplate;
    private MultiAuthProperties properties;
    private InMemoryUserResolver userResolver;
    private MultiAuthService<TestUser, String> multiAuthService;

    @BeforeEach
    void setUp() {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration("127.0.0.1", 6379);
        config.setDatabase(15);
        connectionFactory = new LettuceConnectionFactory(config);
        connectionFactory.afterPropertiesSet();

        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();

        properties = new MultiAuthProperties();
        properties.setAutoRegister(true);
        properties.getSecurity().setKeyPrefix(TEST_PREFIX);
        MultiAuthProperties.WechatMpChannelProperties wxProps = new MultiAuthProperties.WechatMpChannelProperties();
        wxProps.setEnabled(true);
        wxProps.setAppId("wx_concurrent_app");
        wxProps.setAppSecret("SECRET_CONCURRENT");
        wxProps.setRedirectUri("http://127.0.0.1:46298/auth/callback/wechat-mp");
        wxProps.setScope("snsapi_userinfo");
        properties.getChannels().getWechatMp().put("default", wxProps);

        cleanupTestKeys();

        RedisAuthStateStore stateStore = new RedisAuthStateStore(redisTemplate, properties);

        ClientHttpRequestFactory threadSafeFactory = (uri, httpMethod) -> new MockClientHttpRequest(httpMethod, uri) {
            @Override
            protected ClientHttpResponse executeInternal() {
                String path = uri.getPath();
                String json;
                if (path != null && path.contains("/sns/oauth2/access_token")) {
                    json = "{\"access_token\":\"AT_CONC\",\"expires_in\":7200,"
                            + "\"openid\":\"oid_race_001\",\"scope\":\"snsapi_userinfo\"}";
                } else {
                    json = "{\"openid\":\"oid_race_001\",\"nickname\":\"RaceUser\","
                            + "\"headimgurl\":\"https://wx.example.test/race.png\"}";
                }
                MockClientHttpResponse response = new MockClientHttpResponse(
                        json.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
                response.getHeaders().setContentType(MediaType.TEXT_PLAIN);
                return response;
            }
        };

        RestClient.Builder builder = RestClient.builder().requestFactory(threadSafeFactory);
        OutboundAuditClientInterceptor auditInterceptor = new OutboundAuditClientInterceptor(event -> {
        });
        MultiAuthHttpExecutor httpExecutor = new MultiAuthHttpExecutor(builder, auditInterceptor);
        WechatMpAdapter wechatMpAdapter = new WechatMpAdapter(stateStore, properties, httpExecutor);
        AuthChannelRegistry registry = new AuthChannelRegistry(List.of(wechatMpAdapter));

        userResolver = new InMemoryUserResolver();
        multiAuthService = new MultiAuthService<>(
                registry, userResolver, new DummyTokenIssuer(), stateStore, properties);
    }

    @AfterEach
    void tearDown() {
        cleanupTestKeys();
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void twentyConcurrentFirstTimeLoginsForSameOpenIdShouldCreateExactlyOneUser() throws Exception {
        int threads = 20;
        List<String> states = new ArrayList<>(threads);
        for (int i = 0; i < threads; i++) {
            OAuthAuthorizeRequest authz = new OAuthAuthorizeRequest();
            authz.setChannel("wechat-mp");
            OAuthAuthorizeUrlResponse urlResp = multiAuthService.authorizeUrl(authz, AuthContext.empty());
            states.add(urlResp.getState());
        }

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger authenticatedCount = new AtomicInteger(0);
        AtomicInteger lockRejectedCount = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>(threads);

        try {
            for (int i = 0; i < threads; i++) {
                final String state = states.get(i);
                final String code = "code_" + i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    AuthLoginRequest req = new AuthLoginRequest();
                    req.setChannel("wechat-mp");
                    req.setState(state);
                    req.setCredential(code);
                    try {
                        AuthResult<String> res = multiAuthService.login(req, AuthContext.empty());
                        assertThat(res.getStatus()).isEqualTo(AuthResultStatus.AUTHENTICATED);
                        assertThat(res.getToken()).isEqualTo("token:u_1:wechat-mp");
                        authenticatedCount.incrementAndGet();
                    } catch (MultiAuthException ex) {
                        assertThat(ex.getErrorCode()).isEqualTo(AuthErrorCode.CONCURRENT_AUTH_LOCKED);
                        lockRejectedCount.incrementAndGet();
                    }
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(authenticatedCount.get() + lockRejectedCount.get()).isEqualTo(threads);
        assertThat(authenticatedCount.get()).isGreaterThanOrEqualTo(1);
        assertThat(userResolver.userCount()).isEqualTo(1);
        assertThat(userResolver.registerInvocationCount()).isEqualTo(1);
    }

    private void cleanupTestKeys() {
        Set<String> keys = redisTemplate.keys(TEST_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}

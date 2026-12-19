package com.xzmobile.platform.multiauth;

import com.example.host.DummyHostBusinessController;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthRestClientAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSecurityAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthWebAutoConfiguration;
import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.web.MultiAuthController;
import com.xzmobile.platform.multiauth.web.MultiAuthExceptionHandler;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests for Aspect 2 (replay protection scoping), Aspect 5 (default Web endpoints & scoped
 * exception handler), and zero {@code RestClient} bean hijacking.
 */
@SpringBootTest(classes = MultiAuthWebSliceTest.SliceTestConfig.class)
@AutoConfigureMockMvc
class MultiAuthWebSliceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HostRestClientConsumer hostRestClientConsumer;

    @Test
    void hostRestClientShouldNotCollideWithMultiAuthHttpExecutor() {
        assertThat(hostRestClientConsumer.getRestClient()).isNotNull();
    }

    @Test
    void shouldRejectReplayedNonceAndExpiredTimestampWhileAllowingOAuthGetCallback() throws Exception {
        long now = System.currentTimeMillis();
        String nonce = "nonce-unique-123456";
        String loginBody = "{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"secret\"}";

        // 1st POST /auth/login succeeds
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(now))
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nonce)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.token").value("tok:alice"));

        // 2nd POST /auth/login with same X-Nonce is rejected as replay
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(now))
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, nonce)
                        .content(loginBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REPLAY_REJECTED"));

        // Expired X-Timestamp is rejected
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(now - 300_000L))
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, "nonce-fresh-999999")
                        .content(loginBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REPLAY_REJECTED"));

        // OAuth GET /oauth/url & GET /callback/{channel} without replay headers succeed
        mockMvc.perform(get("/auth/oauth/url").param("channel", "wechat-mp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("stub-state"));

        mockMvc.perform(get("/auth/callback/wechat-mp")
                        .param("code", "mock-code")
                        .param("state", "mock-state"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("tok:mock-code"));

        // MultiAuthException thrown in MultiAuthController is handled by scoped handler
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(System.currentTimeMillis()))
                        .header(ReplayProtectionInterceptor.HEADER_NONCE, "nonce-bad-cred-001")
                        .content("{\"channel\":\"password\",\"principal\":\"bad\",\"credential\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void shouldNotInterceptOrCatchExceptionsFromOutOfPackageHostController() throws Exception {
        // Host POST endpoint without X-Timestamp/X-Nonce is NOT blocked by ReplayProtectionInterceptor
        mockMvc.perform(post("/host/echo"))
                .andExpect(status().isOk())
                .andExpect(content().string("host-ok"));

        // Host controller RuntimeException is NOT swallowed by MultiAuthExceptionHandler
        assertThatThrownBy(() -> mockMvc.perform(get("/host/boom")))
                .isInstanceOf(ServletException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldDisableWebBeansWhenWebEnabledIsFalse() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        MultiAuthAutoConfiguration.class,
                        MultiAuthSecurityAutoConfiguration.class,
                        MultiAuthWebAutoConfiguration.class))
                .withPropertyValues("multi-auth.web.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(MultiAuthController.class);
                    assertThat(context).doesNotHaveBean(MultiAuthExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(ReplayProtectionInterceptor.class);
                    assertThat(context).doesNotHaveBean("multiAuthWebMvcConfigurer");
                });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({DummyHostBusinessController.class, HostRestClientConsumer.class})
    @ImportAutoConfiguration({
            ServletWebServerFactoryAutoConfiguration.class,
            DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class,
            JacksonAutoConfiguration.class,
            MultiAuthAutoConfiguration.class,
            MultiAuthSecurityAutoConfiguration.class,
            MultiAuthRestClientAutoConfiguration.class,
            MultiAuthWebAutoConfiguration.class
    })
    static class SliceTestConfig {

        @Bean
        RestClient hostCustomRestClient() {
            return RestClient.builder().build();
        }

        @Bean
        MultiAuthOperations stubMultiAuthOperations() {
            return new MultiAuthOperations() {
                @Override
                public OAuthAuthorizeUrlResponse authorizeUrl(OAuthAuthorizeRequest request, AuthContext context) {
                    return new OAuthAuthorizeUrlResponse("https://example.test/oauth", "stub-state", 300L);
                }

                @Override
                public void sendChallenge(ChallengeSendRequest request, AuthContext context) {
                }

                @Override
                public AuthResult<?> login(AuthLoginRequest request, AuthContext context) {
                    if ("bad".equals(request.getPrincipal())) {
                        throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Bad credentials");
                    }
                    String tokenSubject = request.getPrincipal() != null
                            ? request.getPrincipal()
                            : request.getCredential();
                    return AuthResult.authenticated(request.getChannel(), "tok:" + tokenSubject);
                }

                @Override
                public AuthResult<?> register(AuthRegisterPayload payload, AuthContext context) {
                    return AuthResult.authenticated(payload.getChannel(), "tok:reg");
                }

                @Override
                public AuthResult<?> bind(AuthBindPayload payload, AuthContext context) {
                    return AuthResult.authenticated("bind", "tok:bind");
                }
            };
        }
    }

    static class HostRestClientConsumer {

        private final RestClient restClient;

        HostRestClientConsumer(RestClient restClient) {
            this.restClient = restClient;
        }

        RestClient getRestClient() {
            return restClient;
        }
    }
}

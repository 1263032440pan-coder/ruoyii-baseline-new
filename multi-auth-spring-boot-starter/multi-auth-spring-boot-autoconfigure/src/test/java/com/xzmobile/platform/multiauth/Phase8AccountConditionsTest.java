package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.account.MultiAuthAccountOperations;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAccountAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthCoreAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthMockSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSecurityAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthSmsAutoConfiguration;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthWebAutoConfiguration;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.security.ReplayProtectionInterceptor;
import com.xzmobile.platform.multiauth.spi.AuthAccountBindingStore;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.spi.CurrentAuthUserProvider;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import com.xzmobile.platform.multiauth.testhost.DummyTokenIssuer;
import com.xzmobile.platform.multiauth.testhost.FakePasswordAuthenticator;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import com.xzmobile.platform.multiauth.web.MultiAuthAccountController;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Conditional auto-configuration & silent back-off tests for Phase 8 account binding management.
 */
class Phase8AccountConditionsTest {

    private final WebApplicationContextRunner webContextRunner = new WebApplicationContextRunner()
            .withUserConfiguration(BaseHostSpiConfig.class)
            .withConfiguration(AutoConfigurations.of(
                    JacksonAutoConfiguration.class,
                    DispatcherServletAutoConfiguration.class,
                    WebMvcAutoConfiguration.class,
                    MultiAuthAutoConfiguration.class,
                    MultiAuthSecurityAutoConfiguration.class,
                    MultiAuthMockSmsAutoConfiguration.class,
                    MultiAuthSmsAutoConfiguration.class,
                    MultiAuthCoreAutoConfiguration.class,
                    MultiAuthWebAutoConfiguration.class,
                    MultiAuthAccountAutoConfiguration.class
            ));

    @Test
    void shouldSilentlyBackOffWhenBindingStoreAbsent() {
        webContextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(MultiAuthAccountOperations.class);
            assertThat(context).doesNotHaveBean(MultiAuthAccountController.class);
        });
    }

    @Test
    void shouldRegisterOperationsOnlyWhenWebDisabled() {
        webContextRunner
                .withUserConfiguration(BindingStoreConfig.class, CurrentUserProviderConfig.class)
                .withPropertyValues("multi-auth.web.enabled=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(MultiAuthAccountOperations.class);
                    assertThat(context).doesNotHaveBean(MultiAuthAccountController.class);
                });
    }

    @Test
    void shouldRegisterOperationsOnlyWhenCurrentUserProviderAbsent() {
        webContextRunner
                .withUserConfiguration(BindingStoreConfig.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(MultiAuthAccountOperations.class);
                    assertThat(context).doesNotHaveBean(MultiAuthAccountController.class);
                });
    }

    @Test
    void shouldExposeAccountControllerAndWorkEndToEndWhenBothSpisPresent() throws Exception {
        webContextRunner
                .withUserConfiguration(BindingStoreConfig.class, CurrentUserProviderConfig.class)
                .withPropertyValues("multi-auth.channels.sms.mock-enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(MultiAuthAccountOperations.class);
                    assertThat(context).hasSingleBean(MultiAuthAccountController.class);

                    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

                    mockMvc.perform(get("/auth/account/bindings"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.length()").value(1))
                            .andExpect(jsonPath("$[0].channel").value("password"))
                            .andExpect(jsonPath("$[0].removable").value(false));

                    // Attempt to unbind password fails cleanly via scoped MultiAuthExceptionHandler
                    mockMvc.perform(delete("/auth/account/bindings/password")
                                    .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(System.currentTimeMillis()))
                                    .header(ReplayProtectionInterceptor.HEADER_NONCE, "phase8-cond-nonce-1"))
                            .andExpect(status().isBadRequest())
                            .andExpect(jsonPath("$.code").value("UNSUPPORTED_OPERATION"));

                    // Duplicate password setup rejected with 409 IDENTITY_ALREADY_BOUND
                    mockMvc.perform(post("/auth/account/bind")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .header(ReplayProtectionInterceptor.HEADER_TIMESTAMP, String.valueOf(System.currentTimeMillis()))
                                    .header(ReplayProtectionInterceptor.HEADER_NONCE, "phase8-cond-nonce-2")
                                    .content("{\"channel\":\"password\",\"principal\":\"alice\",\"credential\":\"Secret!123\"}"))
                            .andExpect(status().isConflict())
                            .andExpect(jsonPath("$.code").value("IDENTITY_ALREADY_BOUND"));
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class BaseHostSpiConfig {

        @Bean
        InMemoryUserResolver userResolver() {
            InMemoryUserResolver resolver = new InMemoryUserResolver();
            TestUser alice = new TestUser("u_1", "alice", "Alice");
            alice.setPassword("hashed");
            resolver.linkIdentity(alice, AuthIdentity.builder()
                    .channel("password").appKey("default").principalId("alice").username("alice").build());
            return resolver;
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
    static class BindingStoreConfig {

        @Bean
        AuthAccountBindingStore<TestUser> authAccountBindingStore() {
            return new AuthAccountBindingStore<>() {
                @Override
                public boolean isSameUser(TestUser userA, TestUser userB) {
                    return userA != null && userB != null && Objects.equals(userA.getUserId(), userB.getUserId());
                }

                @Override
                public List<AuthChannelBinding> findBindings(TestUser currentUser, AuthContext context) {
                    return List.of(AuthChannelBinding.builder()
                            .channel("password")
                            .appKey("default")
                            .maskedPrincipal(currentUser.getUsername())
                            .boundAt(Instant.now())
                            .build());
                }

                @Override
                public AuthChannelBinding saveBinding(
                        TestUser currentUser,
                        AuthIdentity verifiedIdentity,
                        String rawCredential,
                        AuthContext context) {
                    return AuthChannelBinding.builder()
                            .channel(verifiedIdentity.getChannel())
                            .appKey(verifiedIdentity.getAppKey())
                            .maskedPrincipal(verifiedIdentity.getPrincipalId())
                            .boundAt(Instant.now())
                            .build();
                }

                @Override
                public void removeBinding(TestUser currentUser, String channel, String appKey, AuthContext context) {
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CurrentUserProviderConfig {

        @Bean
        CurrentAuthUserProvider<TestUser> currentAuthUserProvider(InMemoryUserResolver userResolver) {
            return context -> userResolver.findById("u_1").orElseThrow();
        }
    }
}

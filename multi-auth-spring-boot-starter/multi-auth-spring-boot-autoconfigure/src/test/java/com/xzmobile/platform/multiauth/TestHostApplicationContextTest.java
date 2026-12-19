package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.testhost.TestHostApplication;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Smoke test ensuring the micro fake host boots with zero database dependencies
 * and resolves all Phase 1 starter beans and SPIs.
 */
@SpringBootTest(classes = TestHostApplication.class)
class TestHostApplicationContextTest {

    @Autowired
    private MultiAuthProperties properties;

    @Autowired
    private AuthStateStore stateStore;

    @Autowired
    private AuthUserResolver<TestUser> userResolver;

    @Autowired
    private AuthTokenIssuer<TestUser, String> tokenIssuer;

    @Test
    void fakeHostContextShouldBootAndExecuteSpiRoundTrip() {
        assertThat(properties.isEnabled()).isTrue();
        assertThat(stateStore).isNotNull();

        AuthIdentity identity = AuthIdentity.builder()
                .channel("demo")
                .appKey("default")
                .principalId("user_001")
                .username("user_001")
                .nickname("Demo User")
                .build();

        assertThat(userResolver.findUser(identity, AuthContext.empty())).isEmpty();

        AuthRegisterPayload payload = new AuthRegisterPayload();
        payload.setNickname("Registered Demo");
        TestUser created = userResolver.registerUser(identity, payload, AuthContext.empty());

        assertThat(userResolver.findUser(identity, AuthContext.empty())).isPresent();
        String token = tokenIssuer.issue(created, identity, AuthContext.empty());
        assertThat(token).isEqualTo("token:" + created.getUserId() + ":demo");
    }
}

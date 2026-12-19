package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AbstractChallengeChannelAdapter;
import com.xzmobile.platform.multiauth.channel.AbstractOAuthChannelAdapter;
import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import com.xzmobile.platform.multiauth.state.OAuthStatePayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link AuthChannelAdapter}, {@link AbstractOAuthChannelAdapter},
 * and {@link AbstractChallengeChannelAdapter} template invariants.
 */
class ChannelTemplateAdapterTest {

    private InMemoryAuthStateStore stateStore;
    private MultiAuthProperties properties;

    @BeforeEach
    void setUp() {
        stateStore = new InMemoryAuthStateStore();
        properties = new MultiAuthProperties();
    }

    @Test
    void oauthTemplateShouldGenerateOneTimeStateAndRejectReplayOrChannelMismatch() {
        StubOAuthAdapter oauthAdapter = new StubOAuthAdapter(stateStore, properties);
        StubOAuthAdapter otherOAuthAdapter = new StubOAuthAdapter(stateStore, properties) {
            @Override
            public String channel() {
                return "other-oauth";
            }
        };

        OAuthAuthorizeRequest authzRequest = new OAuthAuthorizeRequest();
        authzRequest.setChannel("stub-oauth");
        authzRequest.setRedirectUri("http://127.0.0.1:46298/auth/callback/stub-oauth");
        OAuthAuthorizeUrlResponse urlResponse = oauthAdapter.buildAuthorizeUrl(authzRequest, AuthContext.empty());

        assertThat(urlResponse.getState()).isNotBlank();
        assertThat(urlResponse.getAuthorizeUrl()).contains("state=" + urlResponse.getState());
        assertThat(urlResponse.getExpiresIn()).isEqualTo(300L);

        // Wrong channel trying to consume another channel's state must fail
        AuthLoginRequest wrongChannelReq = new AuthLoginRequest();
        wrongChannelReq.setChannel("other-oauth");
        wrongChannelReq.setState(urlResponse.getState());
        wrongChannelReq.setCredential("code-123");
        assertThatThrownBy(() -> otherOAuthAdapter.authenticate(wrongChannelReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_OAUTH_STATE);

        // Re-generate a fresh state and consume normally once
        OAuthAuthorizeUrlResponse secondUrl = oauthAdapter.buildAuthorizeUrl(authzRequest, AuthContext.empty());
        AuthLoginRequest validReq = new AuthLoginRequest();
        validReq.setChannel("stub-oauth");
        validReq.setState(secondUrl.getState());
        validReq.setCredential("code-456");

        AuthIdentity identity = oauthAdapter.authenticate(validReq, AuthContext.empty());
        assertThat(identity.getChannel()).isEqualTo("stub-oauth");
        assertThat(identity.getAppKey()).isEqualTo("default");
        assertThat(identity.getPrincipalId()).isEqualTo("oauth-user-code-456");

        // Second use of the same state must fail with INVALID_OAUTH_STATE
        assertThatThrownBy(() -> oauthAdapter.authenticate(validReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_OAUTH_STATE);
    }

    @Test
    void challengeTemplateShouldGenerateCodeVerifyOnceAndDestroyAfterMaxAttempts() {
        AtomicReference<String> sentCodeRef = new AtomicReference<>();
        StubChallengeAdapter challengeAdapter = new StubChallengeAdapter(stateStore, properties, sentCodeRef);

        ChallengeSendRequest sendRequest = new ChallengeSendRequest();
        sendRequest.setChannel("stub-challenge");
        sendRequest.setTarget(" 13800138000 ");
        sendRequest.setScene("login");
        challengeAdapter.sendChallenge(sendRequest, AuthContext.empty());

        String generatedCode = sentCodeRef.get();
        assertThat(generatedCode).matches("\\d{6}");

        // 4 failed attempts keep the code alive; 5th failed attempt destroys it
        AuthLoginRequest wrongCodeReq = new AuthLoginRequest();
        wrongCodeReq.setChannel("stub-challenge");
        wrongCodeReq.setPrincipal("13800138000");
        wrongCodeReq.setCredential("000000".equals(generatedCode) ? "111111" : "000000");

        for (int i = 1; i <= 4; i++) {
            assertThatThrownBy(() -> challengeAdapter.authenticate(wrongCodeReq, AuthContext.empty()))
                    .isInstanceOf(MultiAuthException.class)
                    .extracting("errorCode")
                    .isEqualTo(AuthErrorCode.CHALLENGE_EXPIRED_OR_INVALID);
        }

        assertThatThrownBy(() -> challengeAdapter.authenticate(wrongCodeReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CHALLENGE_ATTEMPTS_EXCEEDED);

        // Even the real code must fail now because the challenge was destroyed
        AuthLoginRequest rightCodeReq = new AuthLoginRequest();
        rightCodeReq.setChannel("stub-challenge");
        rightCodeReq.setPrincipal("13800138000");
        rightCodeReq.setCredential(generatedCode);
        assertThatThrownBy(() -> challengeAdapter.authenticate(rightCodeReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CHALLENGE_EXPIRED_OR_INVALID);

        // Fresh send and single-use consumption succeeds once and cannot be reused
        challengeAdapter.sendChallenge(sendRequest, AuthContext.empty());
        rightCodeReq.setCredential(sentCodeRef.get());
        AuthIdentity identity = challengeAdapter.authenticate(rightCodeReq, AuthContext.empty());
        assertThat(identity.getChannel()).isEqualTo("stub-challenge");
        assertThat(identity.getPrincipalId()).isEqualTo("13800138000");

        assertThatThrownBy(() -> challengeAdapter.authenticate(rightCodeReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CHALLENGE_EXPIRED_OR_INVALID);
    }

    @Test
    void defaultAdapterMethodsShouldThrowUnsupportedOperation() {
        AuthChannelAdapter simpleAdapter = new AuthChannelAdapter() {
            @Override
            public String channel() {
                return "simple";
            }

            @Override
            public AuthIdentity authenticate(AuthLoginRequest request, AuthContext context) {
                return AuthIdentity.builder().channel("simple").principalId("u1").build();
            }
        };

        assertThatThrownBy(() -> simpleAdapter.buildAuthorizeUrl(new OAuthAuthorizeRequest(), AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.UNSUPPORTED_OPERATION);

        assertThatThrownBy(() -> simpleAdapter.sendChallenge(new ChallengeSendRequest(), AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.UNSUPPORTED_OPERATION);
    }

    private static class StubOAuthAdapter extends AbstractOAuthChannelAdapter {

        StubOAuthAdapter(AuthStateStore stateStore, MultiAuthProperties properties) {
            super(stateStore, properties);
        }

        @Override
        public String channel() {
            return "stub-oauth";
        }

        @Override
        protected String doBuildAuthorizeUrl(String appKey, String state, OAuthAuthorizeRequest request, AuthContext context) {
            return "https://oauth.example.test/authorize?state=" + state;
        }

        @Override
        protected AuthIdentity exchangeIdentity(AuthLoginRequest request, OAuthStatePayload statePayload, AuthContext context) {
            return AuthIdentity.builder()
                    .principalId("oauth-user-" + request.getCredential())
                    .openId("oid-" + request.getCredential())
                    .build();
        }
    }

    private static class StubChallengeAdapter extends AbstractChallengeChannelAdapter {

        private final AtomicReference<String> sentCodeRef;

        StubChallengeAdapter(
                AuthStateStore stateStore,
                MultiAuthProperties properties,
                AtomicReference<String> sentCodeRef) {
            super(stateStore, properties);
            this.sentCodeRef = sentCodeRef;
        }

        @Override
        public String channel() {
            return "stub-challenge";
        }

        @Override
        protected void doSendChallenge(String appKey, String target, String code, String scene, AuthContext context) {
            sentCodeRef.set(code);
        }

        @Override
        protected AuthIdentity buildIdentity(String appKey, String target, AuthLoginRequest request, AuthContext context) {
            return AuthIdentity.builder()
                    .principalId(target)
                    .phone(target)
                    .build();
        }
    }
}

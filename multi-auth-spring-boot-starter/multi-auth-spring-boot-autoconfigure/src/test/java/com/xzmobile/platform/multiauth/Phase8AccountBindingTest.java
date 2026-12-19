package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.account.MultiAuthAccountOperations;
import com.xzmobile.platform.multiauth.account.MultiAuthAccountService;
import com.xzmobile.platform.multiauth.account.PrincipalMasker;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.password.PasswordAuthAdapter;
import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.http.OutboundAuditClientInterceptor;
import com.xzmobile.platform.multiauth.model.AuthAccountBindRequest;
import com.xzmobile.platform.multiauth.model.AuthAccountUnbindRequest;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import com.xzmobile.platform.multiauth.spi.AuthAccountBindingStore;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import com.xzmobile.platform.multiauth.testhost.InMemoryUserResolver;
import com.xzmobile.platform.multiauth.testhost.TestHostApplication;
import com.xzmobile.platform.multiauth.testhost.TestUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Phase 8 tests covering {@link MultiAuthAccountOperations}, {@link PrincipalMasker},
 * and the 5 built-in security guardrails.
 */
@SpringBootTest(
        classes = {TestHostApplication.class, Phase8AccountBindingTest.Phase8TestConfig.class},
        properties = {
                "multi-auth.security.cooldown-seconds=0",
                "multi-auth.security.daily-limit-per-target=100",
                "multi-auth.security.daily-limit-per-ip=100",
                "multi-auth.channels.email.from=noreply@xzmobile.test",
                "multi-auth.channels.email.subject=Bind Code",
                "multi-auth.channels.email.content-template=Code is {code}, valid for {ttlMinutes}m.",
                "multi-auth.channels.wechat-mp.default.enabled=true",
                "multi-auth.channels.wechat-mp.default.app-id=wx_phase8_app",
                "multi-auth.channels.wechat-mp.default.app-secret=WX_PHASE8_SECRET",
                "multi-auth.channels.wechat-mp.default.redirect-uri=http://127.0.0.1:46298/auth/callback/wechat-mp",
                "multi-auth.channels.wechat-mp.default.scope=snsapi_userinfo"
        }
)
class Phase8AccountBindingTest {

    @Autowired
    private MultiAuthOperations authOperations;

    @Autowired
    private MultiAuthAccountOperations<TestUser> accountOperations;

    @Autowired
    private InMemoryUserResolver userResolver;

    @Autowired
    private InMemoryTestBindingStore bindingStore;

    @Autowired
    private AuthStateStore stateStore;

    @Autowired
    private CapturingSmsSender smsSender;

    @Autowired
    private JavaMailSender javaMailSender;

    @Autowired
    private MockRestServiceServer mockServer;

    @BeforeEach
    void setUp() {
        userResolver.clear();
        bindingStore.clear();
        smsSender.clear();
        Mockito.reset(javaMailSender);
        mockServer.reset();
    }

    @Test
    void shouldListMaskedBindingsAndComputeRemovableFlag() {
        assertThat(PrincipalMasker.mask("sms", "13800138000")).isEqualTo("138****8000");
        assertThat(PrincipalMasker.mask("sms", "138****8000")).isEqualTo("138****8000");
        assertThat(PrincipalMasker.mask("email", "alice.dev@example.com")).isEqualTo("a***@example.com");
        assertThat(PrincipalMasker.mask("email", "a***@example.com")).isEqualTo("a***@example.com");
        assertThat(PrincipalMasker.mask("wechat-mp", "o6_bmjrPTlm6_2sgVt7hMZOPfL2M")).isEqualTo("o6_****L2M");
        assertThat(PrincipalMasker.mask("wechat-mp", "o6_****L2M")).isEqualTo("o6_****L2M");
        assertThat(PrincipalMasker.mask("wechat-mp", "oid123")).isEqualTo("o****");
        assertThat(PrincipalMasker.mask("password", "alice")).isEqualTo("alice");

        TestUser singleChannelUser = registerWechatUser("oid_single_001", "微信单渠道");
        List<AuthChannelBinding> singleList = accountOperations.listBindings(singleChannelUser, AuthContext.empty());
        assertThat(singleList).hasSize(1);
        assertThat(singleList.get(0).getChannel()).isEqualTo("wechat-mp");
        assertThat(singleList.get(0).getMaskedPrincipal()).isEqualTo("oid****001");
        assertThat(singleList.get(0).isRemovable()).isFalse();

        // Add password + phone -> password stays removable=false, others become removable=true
        singleChannelUser.setPassword("StrongPass123!");
        bindingStore.saveBinding(
                singleChannelUser,
                AuthIdentity.builder().channel("sms").appKey("default").principalId("13800138000").phone("13800138000").build(),
                null,
                AuthContext.empty());

        List<AuthChannelBinding> multiList = accountOperations.listBindings(singleChannelUser, AuthContext.empty());
        assertThat(multiList).hasSize(3);
        AuthChannelBinding pwdBinding = multiList.stream()
                .filter(b -> "password".equals(b.getChannel())).findFirst().orElseThrow();
        AuthChannelBinding smsBinding = multiList.stream()
                .filter(b -> "sms".equals(b.getChannel())).findFirst().orElseThrow();
        AuthChannelBinding wxBinding = multiList.stream()
                .filter(b -> "wechat-mp".equals(b.getChannel())).findFirst().orElseThrow();

        assertThat(pwdBinding.isRemovable()).isFalse();
        assertThat(pwdBinding.getMaskedPrincipal()).isEqualTo(singleChannelUser.getUsername());
        assertThat(smsBinding.isRemovable()).isTrue();
        assertThat(smsBinding.getMaskedPrincipal()).isEqualTo("138****8000");
        assertThat(wxBinding.isRemovable()).isTrue();
    }

    @Test
    void shouldBindSmsAndEmailWithBindSceneChallenge() {
        TestUser user = registerWechatUser("oid_sms_email_01", "多渠道用户");

        String smsCode = sendSmsChallenge("13800138001", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest smsReq = new AuthAccountBindRequest();
        smsReq.setChannel("sms");
        smsReq.setPrincipal("13800138001");
        smsReq.setCredential(smsCode);
        AuthChannelBinding smsResult = accountOperations.bindChannel(user, smsReq, AuthContext.empty());

        assertThat(smsResult.getChannel()).isEqualTo("sms");
        assertThat(smsResult.getMaskedPrincipal()).isEqualTo("138****8001");
        assertThat(smsResult.isRemovable()).isTrue();
        assertThat(user.getPhone()).isEqualTo("13800138001");

        String emailCode = sendEmailChallenge("Alice.Bind@Example.COM", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest emailReq = new AuthAccountBindRequest();
        emailReq.setChannel("email");
        emailReq.setPrincipal("ALICE.BIND@example.com");
        emailReq.setCredential(emailCode);
        AuthChannelBinding emailResult = accountOperations.bindChannel(user, emailReq, AuthContext.empty());

        assertThat(emailResult.getChannel()).isEqualTo("email");
        assertThat(emailResult.getMaskedPrincipal()).isEqualTo("a***@example.com");
        assertThat(emailResult.isRemovable()).isTrue();
        assertThat(user.getEmail()).isEqualTo("alice.bind@example.com");
    }

    @Test
    void shouldRejectLoginSceneCodeWhenBinding() {
        TestUser user = registerWechatUser("oid_scene_guard_01", "场景隔离测试");
        String loginCode = sendSmsChallenge("13900139000", "login");

        AuthAccountBindRequest req = new AuthAccountBindRequest();
        req.setChannel("sms");
        req.setPrincipal("13900139000");
        req.setCredential(loginCode);

        assertThatThrownBy(() -> accountOperations.bindChannel(user, req, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CHALLENGE_EXPIRED_OR_INVALID);
    }

    @Test
    void shouldRejectBindingWhenIdentityAlreadyBoundToAnotherUser() {
        TestUser userA = registerWechatUser("oid_owner_a", "用户A");
        String codeA = sendSmsChallenge("13700137000", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest bindA = new AuthAccountBindRequest();
        bindA.setChannel("sms");
        bindA.setPrincipal("13700137000");
        bindA.setCredential(codeA);
        accountOperations.bindChannel(userA, bindA, AuthContext.empty());

        TestUser userB = registerWechatUser("oid_attacker_b", "用户B");
        String codeB = sendSmsChallenge("13700137000", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest bindB = new AuthAccountBindRequest();
        bindB.setChannel("sms");
        bindB.setPrincipal("13700137000");
        bindB.setCredential(codeB);

        assertThatThrownBy(() -> accountOperations.bindChannel(userB, bindB, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.IDENTITY_ALREADY_BOUND);

        // User A's binding remains intact
        assertThat(userResolver.findUser(
                AuthIdentity.builder().channel("sms").appKey("default").principalId("13700137000").build(),
                AuthContext.empty()))
                .contains(userA);
    }

    @Test
    void shouldBeIdempotentWhenRebindingOwnIdentity() {
        TestUser userA = registerWechatUser("oid_rebind_self", "自己重复绑");
        String code1 = sendSmsChallenge("13600136000", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest req1 = new AuthAccountBindRequest();
        req1.setChannel("sms");
        req1.setPrincipal("13600136000");
        req1.setCredential(code1);
        accountOperations.bindChannel(userA, req1, AuthContext.empty());

        String code2 = sendSmsChallenge("13600136000", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest req2 = new AuthAccountBindRequest();
        req2.setChannel("sms");
        req2.setPrincipal("13600136000");
        req2.setCredential(code2);
        AuthChannelBinding rebound = accountOperations.bindChannel(userA, req2, AuthContext.empty());

        assertThat(rebound.getChannel()).isEqualTo("sms");
        assertThat(rebound.getMaskedPrincipal()).isEqualTo("136****6000");
        assertThat(accountOperations.listBindings(userA, AuthContext.empty())).hasSize(2);
    }

    @Test
    void shouldAllowInitialPasswordSetupForPasswordlessUserAndRejectOverwrite() {
        TestUser wxUser = registerWechatUser("oid_pwdless_01", "免密微信用户");
        assertThat(wxUser.getPassword()).isNull();

        // Weak password rejected by PasswordAuthenticator.validateForRegister
        AuthAccountBindRequest weakReq = new AuthAccountBindRequest();
        weakReq.setChannel("password");
        weakReq.setPrincipal("custom_alice");
        weakReq.setCredential("123");
        assertThatThrownBy(() -> accountOperations.bindChannel(wxUser, weakReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.BAD_REQUEST);

        // Initial password setup succeeds (with decrypted credential simulation + attribute cleanup)
        AuthContext ctx = AuthContext.builder()
                .putAttribute("decryptPrefix", "decrypted:")
                .build();
        AuthAccountBindRequest pwdReq = new AuthAccountBindRequest();
        pwdReq.setChannel("password");
        pwdReq.setPrincipal("custom_alice");
        pwdReq.setCredential("enc:StrongPass!2026");

        AuthChannelBinding saved = accountOperations.bindChannel(wxUser, pwdReq, ctx);
        assertThat(saved.getChannel()).isEqualTo("password");
        assertThat(saved.getMaskedPrincipal()).isEqualTo("custom_alice");
        assertThat(saved.isRemovable()).isFalse();
        assertThat(wxUser.getUsername()).isEqualTo("custom_alice");
        assertThat(wxUser.getPassword()).isEqualTo("decrypted:enc:StrongPass!2026");
        // Decrypted plaintext must be scrubbed from AuthContext after binding
        assertThat(ctx.getAttribute(AuthContext.ATTR_DECRYPTED_CREDENTIAL, String.class)).isNull();

        // Second attempt to bind password without old-password check must be rejected with 409
        AuthAccountBindRequest overwriteReq = new AuthAccountBindRequest();
        overwriteReq.setChannel("password");
        overwriteReq.setPrincipal("custom_alice");
        overwriteReq.setCredential("AnotherPass!2026");

        assertThatThrownBy(() -> accountOperations.bindChannel(wxUser, overwriteReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.IDENTITY_ALREADY_BOUND);
    }

    @Test
    void shouldBlockUnbindingLastRemainingChannel() {
        TestUser user = registerWechatUser("oid_last_lock_01", "防锁死用户");

        // Only 1 channel -> unbind rejected with 400 CANNOT_UNBIND_LAST_CHANNEL
        AuthAccountUnbindRequest unbindWx = new AuthAccountUnbindRequest();
        unbindWx.setChannel("wechat-mp");
        assertThatThrownBy(() -> accountOperations.unbindChannel(user, unbindWx, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .satisfies(ex -> {
                    MultiAuthException mae = (MultiAuthException) ex;
                    assertThat(mae.getErrorCode()).isEqualTo(AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL);
                    assertThat(mae.getHttpStatus()).isEqualTo(400);
                });

        // Bind SMS as 2nd channel -> unbind wechat-mp succeeds
        String code = sendSmsChallenge("13500135000", MultiAuthAccountService.BIND_SCENE);
        AuthAccountBindRequest bindSms = new AuthAccountBindRequest();
        bindSms.setChannel("sms");
        bindSms.setPrincipal("13500135000");
        bindSms.setCredential(code);
        accountOperations.bindChannel(user, bindSms, AuthContext.empty());

        accountOperations.unbindChannel(user, unbindWx, AuthContext.empty());
        List<AuthChannelBinding> remaining = accountOperations.listBindings(user, AuthContext.empty());
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).getChannel()).isEqualTo("sms");
        assertThat(remaining.get(0).isRemovable()).isFalse();

        // Now SMS is the last remaining channel -> unbinding it must be blocked
        AuthAccountUnbindRequest unbindSms = new AuthAccountUnbindRequest();
        unbindSms.setChannel("sms");
        assertThatThrownBy(() -> accountOperations.unbindChannel(user, unbindSms, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL);
    }

    @Test
    void shouldRejectUnbindingPasswordChannel() {
        TestUser user = registerWechatUser("oid_pwd_unbind_01", "密码不可解绑");
        user.setPassword("StrongPass!99");

        AuthAccountUnbindRequest unbindPwd = new AuthAccountUnbindRequest();
        unbindPwd.setChannel("password");
        assertThatThrownBy(() -> accountOperations.unbindChannel(user, unbindPwd, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.UNSUPPORTED_OPERATION);
    }

    @Test
    void shouldProtectConcurrentBindingWithDistributedLock() {
        TestUser user = registerWechatUser("oid_lock_01", "并发锁测试");
        String code = sendSmsChallenge("13400134000", MultiAuthAccountService.BIND_SCENE);

        String heldToken = stateStore.tryAcquireRegisterLock("sms", "13400134000", Duration.ofSeconds(10))
                .orElseThrow();

        AuthAccountBindRequest req = new AuthAccountBindRequest();
        req.setChannel("sms");
        req.setPrincipal("13400134000");
        req.setCredential(code);

        assertThatThrownBy(() -> accountOperations.bindChannel(user, req, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .satisfies(ex -> {
                    MultiAuthException mae = (MultiAuthException) ex;
                    assertThat(mae.getErrorCode()).isEqualTo(AuthErrorCode.CONCURRENT_AUTH_LOCKED);
                    assertThat(mae.getHttpStatus()).isEqualTo(409);
                });

        // Releasing the lock allows a fresh bind attempt to succeed
        stateStore.releaseRegisterLock("sms", "13400134000", heldToken);
        String freshCode = sendSmsChallenge("13400134001", MultiAuthAccountService.BIND_SCENE);
        req.setPrincipal("13400134001");
        req.setCredential(freshCode);
        AuthChannelBinding bound = accountOperations.bindChannel(user, req, AuthContext.empty());
        assertThat(bound.getMaskedPrincipal()).isEqualTo("134****4001");
    }

    @Test
    void shouldBindWechatOAuthChannelUsingOauthCodeAndState() {
        AuthRegisterPayload pwdPayload = new AuthRegisterPayload();
        pwdPayload.setChannel("password");
        pwdPayload.setPrincipal("bob_pwd");
        pwdPayload.setCredential("StrongPass!88");
        AuthIdentity pwdIdentity = AuthIdentity.builder()
                .channel("password").appKey("default").principalId("bob_pwd").username("bob_pwd").build();
        TestUser bob = userResolver.registerUser(pwdIdentity, pwdPayload, AuthContext.empty());

        OAuthAuthorizeRequest authUrlReq = new OAuthAuthorizeRequest();
        authUrlReq.setChannel("wechat-mp");
        OAuthAuthorizeUrlResponse urlResp = authOperations.authorizeUrl(authUrlReq, AuthContext.empty());

        String code = "wx_bind_code_01";
        String openId = "o6_bmjrPTlm6_2sgVt7hMZOPfL2M";
        String accessToken = "wx_at_bind_01";
        mockServer.expect(requestTo("https://api.weixin.qq.com/sns/oauth2/access_token"
                        + "?appid=wx_phase8_app&secret=WX_PHASE8_SECRET&code=" + code
                        + "&grant_type=authorization_code"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"access_token\":\"" + accessToken + "\",\"openid\":\"" + openId
                                + "\",\"scope\":\"snsapi_userinfo\"}",
                        MediaType.TEXT_PLAIN));
        mockServer.expect(requestTo("https://api.weixin.qq.com/sns/userinfo?access_token=" + accessToken
                        + "&openid=" + openId + "&lang=zh_CN"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"openid\":\"" + openId + "\",\"nickname\":\"BobWechat\",\"headimgurl\":\"https://wx.test/bob.png\"}",
                        MediaType.TEXT_PLAIN));

        AuthAccountBindRequest bindReq = new AuthAccountBindRequest();
        bindReq.setChannel("wechat-mp");
        bindReq.setOauthCode(code);
        bindReq.setState(urlResp.getState());

        AuthChannelBinding binding = accountOperations.bindChannel(bob, bindReq, AuthContext.empty());
        mockServer.verify();

        assertThat(binding.getChannel()).isEqualTo("wechat-mp");
        assertThat(binding.getMaskedPrincipal()).isEqualTo("o6_****L2M");
        assertThat(binding.getNickname()).isEqualTo("BobWechat");
        assertThat(binding.isRemovable()).isTrue();
    }

    @Test
    void shouldComputeRemovableByDistinctChannelAndAppKey() {
        TestUser user = registerWechatUser("oid_dup_001", "同渠道多记录");
        AuthIdentity secondSameChannelRecord = AuthIdentity.builder()
                .channel("wechat-mp")
                .appKey("default")
                .principalId("oid_dup_002")
                .openId("oid_dup_002")
                .nickname("同渠道副号")
                .build();
        bindingStore.recordBinding(user, secondSameChannelRecord);

        List<AuthChannelBinding> list = accountOperations.listBindings(user, AuthContext.empty());
        assertThat(list).hasSize(2);
        assertThat(list).allSatisfy(b -> assertThat(b.isRemovable()).isFalse());

        AuthAccountUnbindRequest unbindReq = new AuthAccountUnbindRequest();
        unbindReq.setChannel("wechat-mp");
        unbindReq.setAppKey("default");
        assertThatThrownBy(() -> accountOperations.unbindChannel(user, unbindReq, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL);
    }

    private TestUser registerWechatUser(String openId, String nickname) {
        AuthIdentity identity = AuthIdentity.builder()
                .channel("wechat-mp")
                .appKey("default")
                .principalId(openId)
                .openId(openId)
                .nickname(nickname)
                .build();
        AuthRegisterPayload payload = new AuthRegisterPayload();
        payload.setChannel("wechat-mp");
        payload.setPrincipal(openId);
        payload.setNickname(nickname);
        TestUser user = userResolver.registerUser(identity, payload, AuthContext.empty());
        bindingStore.recordBinding(user, identity);
        return user;
    }

    private String sendSmsChallenge(String phone, String scene) {
        smsSender.clear();
        ChallengeSendRequest req = new ChallengeSendRequest();
        req.setChannel("sms");
        req.setScene(scene);
        req.setTarget(phone);
        authOperations.sendChallenge(req, AuthContext.empty());
        assertThat(smsSender.records()).isNotEmpty();
        return smsSender.records().get(smsSender.records().size() - 1).code();
    }

    private String sendEmailChallenge(String email, String scene) {
        Mockito.reset(javaMailSender);
        ChallengeSendRequest req = new ChallengeSendRequest();
        req.setChannel("email");
        req.setScene(scene);
        req.setTarget(email);
        authOperations.sendChallenge(req, AuthContext.empty());
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(captor.capture());
        Matcher matcher = Pattern.compile("Code is (\\d{6})").matcher(captor.getValue().getText());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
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

    static class InMemoryTestBindingStore implements AuthAccountBindingStore<TestUser> {

        private final InMemoryUserResolver userResolver;
        private final Map<String, List<AuthChannelBinding>> userBindings = new ConcurrentHashMap<>();

        InMemoryTestBindingStore(InMemoryUserResolver userResolver) {
            this.userResolver = userResolver;
        }

        @Override
        public boolean isSameUser(TestUser userA, TestUser userB) {
            return userA != null && userB != null && Objects.equals(userA.getUserId(), userB.getUserId());
        }

        @Override
        public String resolveDefaultUsername(TestUser currentUser, AuthContext context) {
            return currentUser != null ? currentUser.getUsername() : null;
        }

        @Override
        public List<AuthChannelBinding> findBindings(TestUser currentUser, AuthContext context) {
            TestUser fresh = userResolver.findById(currentUser.getUserId()).orElse(currentUser);
            List<AuthChannelBinding> list = new ArrayList<>();
            if (StringUtils.hasText(fresh.getPassword())) {
                list.add(AuthChannelBinding.builder()
                        .channel(PasswordAuthAdapter.CHANNEL)
                        .appKey(AuthLoginRequest.DEFAULT_APP_KEY)
                        .maskedPrincipal(fresh.getUsername())
                        .boundAt(Instant.now())
                        .build());
            }
            List<AuthChannelBinding> extra = userBindings.get(fresh.getUserId());
            if (extra != null) {
                list.addAll(extra);
            }
            return list;
        }

        @Override
        public AuthChannelBinding saveBinding(
                TestUser currentUser,
                AuthIdentity verifiedIdentity,
                String rawCredential,
                AuthContext context) {
            String channel = verifiedIdentity.getChannel();
            String appKey = StringUtils.hasText(verifiedIdentity.getAppKey())
                    ? verifiedIdentity.getAppKey().trim()
                    : AuthLoginRequest.DEFAULT_APP_KEY;
            if (PasswordAuthAdapter.CHANNEL.equals(channel)) {
                currentUser.setUsername(verifiedIdentity.getPrincipalId());
                currentUser.setPassword(rawCredential);
                userResolver.linkIdentity(currentUser, verifiedIdentity);
                return AuthChannelBinding.builder()
                        .channel(PasswordAuthAdapter.CHANNEL)
                        .appKey(appKey)
                        .maskedPrincipal(currentUser.getUsername())
                        .boundAt(Instant.now())
                        .build();
            }

            if ("sms".equals(channel)) {
                currentUser.setPhone(verifiedIdentity.getPhone());
            } else if ("email".equals(channel)) {
                currentUser.setEmail(verifiedIdentity.getEmail());
            }
            userResolver.linkIdentity(currentUser, verifiedIdentity);

            AuthChannelBinding view = AuthChannelBinding.builder()
                    .channel(channel)
                    .appKey(appKey)
                    .maskedPrincipal(PrincipalMasker.mask(channel, verifiedIdentity.getPrincipalId()))
                    .nickname(verifiedIdentity.getNickname())
                    .avatar(verifiedIdentity.getAvatar())
                    .boundAt(Instant.now())
                    .build();
            userBindings.compute(currentUser.getUserId(), (id, existing) -> {
                List<AuthChannelBinding> updated = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
                updated.removeIf(b -> channel.equals(b.getChannel()) && appKey.equals(b.resolvedAppKey()));
                updated.add(view);
                return updated;
            });
            return view;
        }

        @Override
        public void removeBinding(TestUser currentUser, String channel, String appKey, AuthContext context) {
            userResolver.unlinkChannel(currentUser, channel, appKey);
            userBindings.computeIfPresent(currentUser.getUserId(), (id, existing) -> {
                List<AuthChannelBinding> updated = new ArrayList<>(existing);
                updated.removeIf(b -> channel.equals(b.getChannel()) && appKey.equals(b.resolvedAppKey()));
                return updated;
            });
        }

        void recordBinding(TestUser user, AuthIdentity identity) {
            AuthChannelBinding view = AuthChannelBinding.builder()
                    .channel(identity.getChannel())
                    .appKey(StringUtils.hasText(identity.getAppKey()) ? identity.getAppKey() : "default")
                    .maskedPrincipal(PrincipalMasker.mask(identity.getChannel(), identity.getPrincipalId()))
                    .nickname(identity.getNickname())
                    .avatar(identity.getAvatar())
                    .boundAt(Instant.now())
                    .build();
            userBindings.computeIfAbsent(user.getUserId(), k -> new ArrayList<>()).add(view);
        }

        void clear() {
            userBindings.clear();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Phase8TestConfig {

        @Bean
        @Primary
        AuthStateStore testInMemoryStateStore() {
            return new InMemoryAuthStateStore();
        }

        @Bean
        @Primary
        PasswordAuthenticator<TestUser> strictPasswordAuthenticator(InMemoryUserResolver userResolver) {
            return new PasswordAuthenticator<>() {
                @Override
                public TestUser authenticate(String username, String rawPassword, AuthContext context) {
                    TestUser user = userResolver.findByUsername("default", username)
                            .orElseThrow(() -> new MultiAuthException(
                                    AuthErrorCode.INVALID_CREDENTIALS, "Invalid username or password"));
                    if (user.getPassword() == null || !user.getPassword().equals(rawPassword)) {
                        throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Invalid username or password");
                    }
                    return user;
                }

                @Override
                public void validateForRegister(String username, String rawPassword, AuthContext context) {
                    String decrypted = rawPassword;
                    if (rawPassword != null && rawPassword.startsWith("enc:") && context != null) {
                        String prefix = context.getAttribute("decryptPrefix", String.class);
                        if (prefix != null) {
                            decrypted = prefix + rawPassword;
                            context.putAttribute(AuthContext.ATTR_DECRYPTED_CREDENTIAL, decrypted);
                        }
                    }
                    if (decrypted == null || decrypted.length() < 8) {
                        throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Password too short");
                    }
                }
            };
        }

        @Bean
        InMemoryTestBindingStore inMemoryTestBindingStore(InMemoryUserResolver userResolver) {
            return new InMemoryTestBindingStore(userResolver);
        }

        @Bean
        CapturingSmsSender capturingSmsSender() {
            return new CapturingSmsSender();
        }

        @Bean
        JavaMailSender mockJavaMailSender() {
            return Mockito.mock(JavaMailSender.class);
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
    }
}

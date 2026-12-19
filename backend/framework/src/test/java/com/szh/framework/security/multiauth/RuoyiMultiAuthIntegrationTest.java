package com.szh.framework.security.multiauth;

import com.szh.common.core.domain.entity.SysRole;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.domain.model.LoginUser;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.utils.SecurityUtils;
import com.szh.framework.log.ThirdApiLogRecorder;
import com.szh.framework.security.handle.LogoutSuccessHandlerImpl;
import com.szh.framework.web.service.RsaKeyService;
import com.szh.framework.web.service.SysPasswordService;
import com.szh.framework.web.service.TokenService;
import com.szh.system.domain.SysThirdApiLog;
import com.szh.system.domain.SysUserAuth;
import com.szh.system.mapper.SysUserAuthMapper;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthOutboundHttpEvent;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
import com.szh.common.utils.spring.SpringUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 4 宿主单向适配与 7 处耦合点收口单元测试。
 */
@ExtendWith(MockitoExtension.class)
class RuoyiMultiAuthIntegrationTest {

    @Mock
    private RedisCache redisCache;

    @Mock
    private ISysUserService userService;

    @Mock
    private SysUserAuthMapper userAuthMapper;

    @Mock
    private ThirdApiLogRecorder thirdApiLogRecorder;

    @BeforeEach
    void setUpSpringUtils() {
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.setUseCodeAsDefaultMessage(true);
        beanFactory.registerSingleton("messageSource", (MessageSource) messageSource);
        new SpringUtils().postProcessBeanFactory(beanFactory);
    }

    @AfterEach
    void clearSpringUtils() {
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", null);
    }

    @Test
    void rsaKeyServiceShouldUseIsolatedLoginRsaPrefix() {
        RsaKeyService rsaKeyService = new RsaKeyService();
        ReflectionTestUtils.setField(rsaKeyService, "redisCache", redisCache);
        ReflectionTestUtils.setField(rsaKeyService, "rsaEnabled", true);
        ReflectionTestUtils.setField(rsaKeyService, "rsaKeyTtl", 60);

        var vo = rsaKeyService.generateAndStoreKeyPair();
        assertThat(vo.getUuid()).isNotBlank();

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisCache).setCacheObject(keyCaptor.capture(), anyString(), eq(60), eq(TimeUnit.SECONDS));
        assertThat(keyCaptor.getValue())
                .startsWith("login_rsa:")
                .doesNotContain("login_tokens:");
    }

    @Test
    void tokenServiceShouldIgnoreCookieAndQueryParamOnAuthRoutesAndRestrictQueryToken() {
        TokenService tokenService = new TokenService();
        ReflectionTestUtils.setField(tokenService, "header", "Authorization");

        // /auth/** ignores Cookie and ?token=
        MockHttpServletRequest authReq = new MockHttpServletRequest("GET", "/panyuchi/auth/callback/wechat-mp");
        authReq.setContextPath("/panyuchi");
        authReq.setCookies(new Cookie("Authorization", "cookie-jwt-123"));
        authReq.setParameter("token", "query-jwt-456");
        assertThat(tokenService.getToken(authReq)).isNull();

        // Arbitrary business endpoint rejects ?token= query parameter
        MockHttpServletRequest bizReq = new MockHttpServletRequest("GET", "/panyuchi/system/user/list");
        bizReq.setContextPath("/panyuchi");
        bizReq.setParameter("token", "query-jwt-456");
        assertThat(tokenService.getToken(bizReq)).isNull();

        // Download endpoint allows ?token=
        MockHttpServletRequest downloadReq = new MockHttpServletRequest("GET", "/panyuchi/common/download");
        downloadReq.setContextPath("/panyuchi");
        downloadReq.setParameter("token", "Bearer download-jwt-789");
        assertThat(tokenService.getToken(downloadReq)).isEqualTo("download-jwt-789");

        // Regular business endpoint still honors Authorization Cookie
        MockHttpServletRequest cookieReq = new MockHttpServletRequest("GET", "/panyuchi/getInfo");
        cookieReq.setContextPath("/panyuchi");
        cookieReq.setCookies(new Cookie("Authorization", "cookie-jwt-123"));
        assertThat(tokenService.getToken(cookieReq)).isEqualTo("cookie-jwt-123");
    }

    @Test
    void logoutSuccessHandlerShouldExpireAuthorizationCookie() throws Exception {
        LogoutSuccessHandlerImpl handler = new LogoutSuccessHandlerImpl();
        TokenService tokenService = org.mockito.Mockito.mock(TokenService.class);
        ReflectionTestUtils.setField(handler, "tokenService", tokenService);
        ReflectionTestUtils.setField(handler, "tokenHeader", "Authorization");

        MockHttpServletRequest req = new MockHttpServletRequest();
        MockHttpServletResponse resp = new MockHttpServletResponse();
        when(tokenService.getLoginUser(req)).thenReturn(null);

        handler.onLogoutSuccess(req, resp, null);

        Cookie cleared = resp.getCookie("Authorization");
        assertThat(cleared).isNotNull();
        assertThat(cleared.getMaxAge()).isZero();
        assertThat(cleared.getPath()).isEqualTo("/");
        assertThat(cleared.isHttpOnly()).isTrue();
    }

    @Test
    void userResolverShouldAutoRegisterPasswordlessUserWithDefaultDeptAndExternalRoleAndSupportUnionIdAndBind() {
        RuoyiMultiAuthProperties props = new RuoyiMultiAuthProperties();
        props.setDefaultDeptId(200L);
        props.setDefaultRoleIds(List.of(200L));

        RuoyiAuthUserResolver resolver = new RuoyiAuthUserResolver(userService, userAuthMapper, props);

        AuthIdentity wxIdentity = AuthIdentity.builder()
                .channel("wechat-mp")
                .appKey("default")
                .principalId("oid_test_001")
                .openId("oid_test_001")
                .unionId("uid_test_001")
                .nickname("微信用户A")
                .avatar("https://wx.example.test/a.png")
                .build();

        when(userService.checkUserNameUnique(any(SysUser.class))).thenReturn(true);
        doAnswer(inv -> {
            SysUser u = inv.getArgument(0);
            u.setUserId(1001L);
            return 1;
        }).when(userService).insertUser(any(SysUser.class));

        SysUser hydrated = new SysUser(1001L);
        hydrated.setUserName("wx_test");
        hydrated.setDeptId(200L);
        hydrated.setPassword("");
        SysRole extRole = new SysRole(200L);
        extRole.setRoleKey("external_user");
        hydrated.setRoles(List.of(extRole));
        when(userService.selectUserById(1001L)).thenReturn(hydrated);

        AuthRegisterPayload payload = new AuthRegisterPayload();
        payload.setNickname("微信用户A");
        SysUser created = resolver.registerUser(wxIdentity, payload, AuthContext.empty());

        ArgumentCaptor<SysUser> userCaptor = ArgumentCaptor.forClass(SysUser.class);
        verify(userService).insertUser(userCaptor.capture());
        SysUser insertedUser = userCaptor.getValue();
        assertThat(insertedUser.getDeptId()).isEqualTo(200L);
        assertThat(insertedUser.getRoleIds()).containsExactly(200L);
        assertThat(insertedUser.getPassword()).isEmpty();
        assertThat(insertedUser.getPwdUpdateDate()).isNull();
        assertThat(insertedUser.getUserName()).startsWith("wx_");
        assertThat(insertedUser.getUserName().length()).isLessThanOrEqualTo(30);

        ArgumentCaptor<SysUserAuth> authCaptor = ArgumentCaptor.forClass(SysUserAuth.class);
        verify(userAuthMapper).insertUserAuth(authCaptor.capture());
        assertThat(authCaptor.getValue().getUserId()).isEqualTo(1001L);
        assertThat(authCaptor.getValue().getChannel()).isEqualTo("wechat-mp");
        assertThat(authCaptor.getValue().getOpenId()).isEqualTo("oid_test_001");
        assertThat(authCaptor.getValue().getUnionId()).isEqualTo("uid_test_001");

        // Role authority mapping check for external_user vs admin
        LoginUser extLoginUser = new LoginUser(created.getUserId(), created.getDeptId(), created, Set.of());
        List<String> authorities = extLoginUser.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
        assertThat(authorities).containsExactly("ROLE_external_user");

        // UnionId cross-appKey lookup
        AuthIdentity secondAppIdentity = AuthIdentity.builder()
                .channel("wechat-mp")
                .appKey("h5_sub")
                .principalId("oid_test_002")
                .openId("oid_test_002")
                .unionId("uid_test_001")
                .build();
        SysUserAuth unionBinding = new SysUserAuth();
        unionBinding.setUserId(1001L);
        when(userAuthMapper.selectByChannelAndOpenId("wechat-mp", "h5_sub", "oid_test_002")).thenReturn(null);
        when(userAuthMapper.selectByChannelAndUnionId("wechat-mp", "uid_test_001")).thenReturn(unionBinding);

        Optional<SysUser> foundViaUnion = resolver.findUser(secondAppIdentity, AuthContext.empty());
        assertThat(foundViaUnion).isPresent();
        assertThat(foundViaUnion.get().getUserId()).isEqualTo(1001L);

        // Bind existing account
        SysUser existingBob = new SysUser(2002L);
        existingBob.setUserName("bob");
        when(userService.selectUserByUserName("bob")).thenReturn(existingBob);
        when(userService.selectUserById(2002L)).thenReturn(existingBob);

        AuthBindPayload bindPayload = new AuthBindPayload();
        bindPayload.setPrincipal("bob");
        SysUser bound = resolver.bindUser(wxIdentity, bindPayload, AuthContext.empty());
        assertThat(bound.getUserId()).isEqualTo(2002L);
    }

    @Test
    void passwordAuthenticatorAndOutboundListenerShouldEnforceSecurityAndForwardEvents() {
        SysPasswordService passwordService = new SysPasswordService();
        ReflectionTestUtils.setField(passwordService, "redisCache", redisCache);
        ReflectionTestUtils.setField(passwordService, "maxRetryCount", 5);
        ReflectionTestUtils.setField(passwordService, "lockTime", 10);

        RsaKeyService rsaKeyService = new RsaKeyService();
        ReflectionTestUtils.setField(rsaKeyService, "rsaEnabled", true);

        RuoyiPasswordAuthenticator authenticator = new RuoyiPasswordAuthenticator(
                userService, passwordService, rsaKeyService);
        ReflectionTestUtils.setField(authenticator, "allowPlainPassword", true);

        SysUser pwdUser = new SysUser(10L);
        pwdUser.setUserName("alice");
        pwdUser.setPassword(SecurityUtils.encryptPassword("AlicePass99!"));
        pwdUser.setStatus("0");
        pwdUser.setDelFlag("0");

        when(userService.selectUserByUserName("alice")).thenReturn(pwdUser);
        when(redisCache.getCacheObject(anyString())).thenReturn(0);

        SysUser authenticated = authenticator.authenticate("alice", "AlicePass99!", AuthContext.empty());
        assertThat(authenticated.getUserId()).isEqualTo(10L);

        assertThatThrownBy(() -> authenticator.authenticate("alice", "WrongPass!", AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_CREDENTIALS);

        // Outbound audit listener mapping
        RuoyiMultiAuthEventListener listener = new RuoyiMultiAuthEventListener(thirdApiLogRecorder);
        MultiAuthOutboundHttpEvent event = new MultiAuthOutboundHttpEvent(
                this,
                "wechat-mp",
                "GET",
                "https://api.weixin.qq.com/sns/oauth2/access_token?appid=wx123&secret=***&code=***",
                200,
                "",
                "{\"access_token\":\"***\",\"openid\":\"oid_1\"}",
                45L,
                null);
        listener.onOutboundHttp(event);

        ArgumentCaptor<SysThirdApiLog> logCaptor = ArgumentCaptor.forClass(SysThirdApiLog.class);
        verify(thirdApiLogRecorder).submit(logCaptor.capture());
        SysThirdApiLog submitted = logCaptor.getValue();
        assertThat(submitted.getProviderCode()).isEqualTo("wechat-mp");
        assertThat(submitted.getRequestUrl()).contains("secret=***").contains("code=***");
        assertThat(submitted.getResponseBody()).contains("\"access_token\":\"***\"");
        assertThat(submitted.getStatus()).isEqualTo(0);
    }
}

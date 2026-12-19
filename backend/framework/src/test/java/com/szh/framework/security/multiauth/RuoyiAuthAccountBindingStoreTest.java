package com.szh.framework.security.multiauth;

import com.szh.common.core.domain.entity.SysUser;
import com.szh.system.domain.SysUserAuth;
import com.szh.system.mapper.SysUserAuthMapper;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.InMemoryAuthStateStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link RuoyiAuthAccountBindingStore} 单元测试：覆盖脱敏查询、主表联动、免密首次设密与防并发锁死。
 */
@ExtendWith(MockitoExtension.class)
class RuoyiAuthAccountBindingStoreTest {

    @Mock
    private ISysUserService userService;

    @Mock
    private SysUserAuthMapper userAuthMapper;

    private AuthStateStore stateStore;
    private RuoyiAuthAccountBindingStore bindingStore;

    @BeforeEach
    void setUp() {
        stateStore = new InMemoryAuthStateStore();
        bindingStore = new RuoyiAuthAccountBindingStore(userService, userAuthMapper, stateStore);
    }

    @Test
    void findBindingsShouldIncludePasswordOnlyWhenSetAndMaskPrincipals() {
        SysUser passwordlessUser = new SysUser(10L);
        passwordlessUser.setUserName("wx_abc123");
        passwordlessUser.setPassword("");

        SysUserAuth wxRow = new SysUserAuth();
        wxRow.setUserId(10L);
        wxRow.setChannel("wechat-mp");
        wxRow.setAppKey("default");
        wxRow.setOpenId("o6_bmjrPTlm6_2sgVt7hMZOPfL2M");
        wxRow.setNickname("测试微信");
        wxRow.setBindTime(new Date());

        when(userService.selectUserById(10L)).thenReturn(passwordlessUser);
        when(userAuthMapper.selectListByUserId(10L)).thenReturn(List.of(wxRow));

        List<AuthChannelBinding> withoutPwd = bindingStore.findBindings(passwordlessUser, AuthContext.empty());
        assertThat(withoutPwd).hasSize(1);
        assertThat(withoutPwd.get(0).getChannel()).isEqualTo("wechat-mp");
        assertThat(withoutPwd.get(0).getMaskedPrincipal()).isEqualTo("o6_****L2M");

        passwordlessUser.setPassword("$2a$10$hashedvalue");
        passwordlessUser.setPwdUpdateDate(new Date());
        List<AuthChannelBinding> withPwd = bindingStore.findBindings(passwordlessUser, AuthContext.empty());
        assertThat(withPwd).hasSize(2);
        assertThat(withPwd.get(0).getChannel()).isEqualTo("password");
        assertThat(withPwd.get(0).getMaskedPrincipal()).isEqualTo("wx_abc123");
    }

    @Test
    void saveBindingShouldSyncPhoneEmailAndAllowInitialPasswordOnlyOnce() {
        SysUser fresh = new SysUser(20L);
        fresh.setUserName("wx_user20");
        fresh.setPassword("");
        fresh.setDeptId(100L);
        when(userService.selectUserById(20L)).thenReturn(fresh);

        // 1. Bind SMS -> inserts sys_user_auth and updates sys_user.phonenumber
        when(userAuthMapper.selectByChannelAndOpenId("sms", "default", "13800138000")).thenReturn(null);
        when(userService.checkPhoneUnique(any(SysUser.class))).thenReturn(true);

        AuthIdentity smsIdentity = AuthIdentity.builder()
                .channel("sms")
                .appKey("default")
                .principalId("13800138000")
                .phone("13800138000")
                .build();
        AuthChannelBinding smsBinding = bindingStore.saveBinding(fresh, smsIdentity, null, AuthContext.empty());
        assertThat(smsBinding.getMaskedPrincipal()).isEqualTo("138****8000");
        verify(userAuthMapper).deleteByUserIdAndChannel(20L, "sms", "default");
        verify(userAuthMapper).insertUserAuth(any(SysUserAuth.class));
        assertThat(fresh.getPhonenumber()).isEqualTo("13800138000");
        verify(userService).updateUserProfile(fresh);

        // 2. Bind email -> conflict rejected with 409
        when(userAuthMapper.selectByChannelAndOpenId("email", "default", "dup@test.com")).thenReturn(null);
        when(userService.checkEmailUnique(any(SysUser.class))).thenReturn(false);
        AuthIdentity dupEmail = AuthIdentity.builder()
                .channel("email")
                .appKey("default")
                .principalId("dup@test.com")
                .email("dup@test.com")
                .build();
        assertThatThrownBy(() -> bindingStore.saveBinding(fresh, dupEmail, null, AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.IDENTITY_ALREADY_BOUND);

        // 3. Initial password setup succeeds via resetUserPwd
        AuthIdentity pwdIdentity = AuthIdentity.builder()
                .channel("password")
                .appKey("default")
                .principalId("wx_user20")
                .username("wx_user20")
                .build();
        AuthChannelBinding pwdBinding = bindingStore.saveBinding(fresh, pwdIdentity, "StrongPass!99", AuthContext.empty());
        assertThat(pwdBinding.getChannel()).isEqualTo("password");
        ArgumentCaptor<String> encodedPwdCaptor = ArgumentCaptor.forClass(String.class);
        verify(userService).resetUserPwd(eq(20L), encodedPwdCaptor.capture());
        assertThat(encodedPwdCaptor.getValue()).isNotBlank().isNotEqualTo("StrongPass!99");

        // 4. Subsequent password overwrite rejected
        fresh.setPassword(encodedPwdCaptor.getValue());
        assertThatThrownBy(() -> bindingStore.saveBinding(fresh, pwdIdentity, "AnotherPass!88", AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.IDENTITY_ALREADY_BOUND);
    }

    @Test
    void removeBindingShouldEnforceDistributedLockAndPreventLastChannelLockout() {
        SysUser user = new SysUser(30L);
        user.setUserName("sms_user30");
        user.setPassword("");

        SysUserAuth smsRow = new SysUserAuth();
        smsRow.setUserId(30L);
        smsRow.setChannel("sms");
        smsRow.setAppKey("default");
        smsRow.setOpenId("13900139000");

        when(userService.selectUserById(30L)).thenReturn(user);
        when(userAuthMapper.selectListByUserId(30L)).thenReturn(List.of(smsRow));

        // 1. Concurrent unbind blocked when lock is held
        String heldToken = stateStore.tryAcquireRegisterLock("__account_unbind__", "30", Duration.ofSeconds(5))
                .orElseThrow();
        assertThatThrownBy(() -> bindingStore.removeBinding(user, "sms", "default", AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CONCURRENT_AUTH_LOCKED);
        stateStore.releaseRegisterLock("__account_unbind__", "30", heldToken);

        // 2. Removing the only channel is blocked
        assertThatThrownBy(() -> bindingStore.removeBinding(user, "sms", "default", AuthContext.empty()))
                .isInstanceOf(MultiAuthException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL);

        // 3. With a second channel present, remove succeeds cleanly
        SysUserAuth wxRow = new SysUserAuth();
        wxRow.setUserId(30L);
        wxRow.setChannel("wechat-mp");
        wxRow.setAppKey("default");
        wxRow.setOpenId("o6_test_30");
        when(userAuthMapper.selectListByUserId(30L)).thenReturn(List.of(smsRow, wxRow));

        bindingStore.removeBinding(user, "sms", "default", AuthContext.empty());
        verify(userAuthMapper).deleteByUserIdAndChannel(30L, "sms", "default");
    }

    @Test
    void mailStarterClasspathShouldBeAvailableAndSaveEmailBindingShouldSyncUserEmail() throws ClassNotFoundException {
        Class<?> mailSenderClass = Class.forName("org.springframework.mail.javamail.JavaMailSender");
        assertThat(mailSenderClass).isNotNull();

        SysUser fresh = new SysUser(40L);
        fresh.setUserName("email_user40");
        fresh.setPassword("");
        fresh.setDeptId(200L);
        when(userService.selectUserById(40L)).thenReturn(fresh);
        when(userAuthMapper.selectByChannelAndOpenId("email", "default", "alice@example.com")).thenReturn(null);
        when(userService.checkEmailUnique(any(SysUser.class))).thenReturn(true);

        AuthIdentity emailIdentity = AuthIdentity.builder()
                .channel("email")
                .appKey("default")
                .principalId("alice@example.com")
                .email("alice@example.com")
                .build();
        AuthChannelBinding emailBinding = bindingStore.saveBinding(fresh, emailIdentity, null, AuthContext.empty());
        assertThat(emailBinding.getChannel()).isEqualTo("email");
        assertThat(emailBinding.getMaskedPrincipal()).isEqualTo("a***@example.com");
        assertThat(fresh.getEmail()).isEqualTo("alice@example.com");
        verify(userService).updateUserProfile(fresh);
    }
}

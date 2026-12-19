package com.szh.framework.security.multiauth;

import com.alibaba.fastjson2.JSON;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.StringUtils;
import com.szh.system.domain.SysUserAuth;
import com.szh.system.mapper.SysUserAuthMapper;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.account.PrincipalMasker;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.spi.AuthAccountBindingStore;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 宿主侧可选 SPI {@link AuthAccountBindingStore} 实现：
 * 负责已登录用户的多渠道绑定查询、渠道落库（含 sys_user 手机/邮箱/初始密码联动）与并发安全解绑。
 */
@Component
public class RuoyiAuthAccountBindingStore implements AuthAccountBindingStore<SysUser> {

    private static final String PASSWORD_CHANNEL = "password";
    private static final String UNBIND_LOCK_CHANNEL = "__account_unbind__";
    private static final Duration UNBIND_LOCK_TTL = Duration.ofSeconds(5);

    private final ISysUserService userService;
    private final SysUserAuthMapper userAuthMapper;
    private final AuthStateStore stateStore;

    public RuoyiAuthAccountBindingStore(
            ISysUserService userService,
            SysUserAuthMapper userAuthMapper,
            AuthStateStore stateStore) {
        this.userService = Objects.requireNonNull(userService, "userService must not be null");
        this.userAuthMapper = Objects.requireNonNull(userAuthMapper, "userAuthMapper must not be null");
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
    }

    @Override
    public boolean isSameUser(SysUser userA, SysUser userB) {
        return userA != null
                && userB != null
                && userA.getUserId() != null
                && Objects.equals(userA.getUserId(), userB.getUserId());
    }

    @Override
    public String resolveDefaultUsername(SysUser currentUser, AuthContext context) {
        if (currentUser == null || currentUser.getUserId() == null) {
            return currentUser != null ? currentUser.getUserName() : null;
        }
        SysUser fresh = userService.selectUserById(currentUser.getUserId());
        return fresh != null ? fresh.getUserName() : currentUser.getUserName();
    }

    @Override
    public List<AuthChannelBinding> findBindings(SysUser currentUser, AuthContext context) {
        if (currentUser == null || currentUser.getUserId() == null) {
            return List.of();
        }
        SysUser fresh = userService.selectUserById(currentUser.getUserId());
        if (fresh == null) {
            return List.of();
        }
        List<AuthChannelBinding> result = new ArrayList<>();
        if (StringUtils.isNotEmpty(fresh.getPassword())) {
            result.add(AuthChannelBinding.builder()
                    .channel(PASSWORD_CHANNEL)
                    .appKey(AuthLoginRequest.DEFAULT_APP_KEY)
                    .maskedPrincipal(fresh.getUserName())
                    .boundAt(fresh.getPwdUpdateDate() != null ? fresh.getPwdUpdateDate().toInstant() : null)
                    .build());
        }
        List<SysUserAuth> authRows = userAuthMapper.selectListByUserId(fresh.getUserId());
        if (authRows != null) {
            for (SysUserAuth row : authRows) {
                if (row == null || StringUtils.isEmpty(row.getChannel())) {
                    continue;
                }
                Instant boundAt = row.getBindTime() != null
                        ? row.getBindTime().toInstant()
                        : (row.getCreateTime() != null ? row.getCreateTime().toInstant() : null);
                result.add(AuthChannelBinding.builder()
                        .channel(row.getChannel())
                        .appKey(resolvedAppKey(row.getAppKey()))
                        .maskedPrincipal(PrincipalMasker.mask(row.getChannel(), row.getOpenId()))
                        .nickname(row.getNickname())
                        .avatar(row.getAvatar())
                        .boundAt(boundAt)
                        .build());
            }
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AuthChannelBinding saveBinding(
            SysUser currentUser,
            AuthIdentity verifiedIdentity,
            String rawCredential,
            AuthContext context) {
        if (currentUser == null || currentUser.getUserId() == null || verifiedIdentity == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "当前账号或绑定身份信息不完整");
        }
        SysUser fresh = userService.selectUserById(currentUser.getUserId());
        if (fresh == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "当前系统账号不存在");
        }

        String channel = normalizeChannel(verifiedIdentity.getChannel());
        String appKey = resolvedAppKey(verifiedIdentity.getAppKey());

        if (PASSWORD_CHANNEL.equals(channel)) {
            return saveInitialPassword(fresh, verifiedIdentity, rawCredential, appKey);
        }

        String openId = verifiedIdentity.getPrincipalId();
        SysUserAuth existing = userAuthMapper.selectByChannelAndOpenId(channel, appKey, openId);
        if (existing != null && !Objects.equals(existing.getUserId(), fresh.getUserId())) {
            throw new MultiAuthException(AuthErrorCode.IDENTITY_ALREADY_BOUND, "该渠道账号已被其他用户绑定");
        }

        Instant now = Instant.now();
        if (existing != null) {
            applyIdentityAttributes(existing, verifiedIdentity);
            userAuthMapper.updateUserAuthProfile(existing);
        } else {
            // 同 (userId, channel, appKey) 采用换绑覆盖，保证单账号每渠道映射清晰
            userAuthMapper.deleteByUserIdAndChannel(fresh.getUserId(), channel, appKey);
            SysUserAuth created = new SysUserAuth();
            created.setUserId(fresh.getUserId());
            created.setChannel(channel);
            created.setAppKey(appKey);
            created.setOpenId(openId);
            applyIdentityAttributes(created, verifiedIdentity);
            created.setBindTime(Date.from(now));
            userAuthMapper.insertUserAuth(created);
        }

        syncHostProfileContact(fresh, channel, verifiedIdentity);

        return AuthChannelBinding.builder()
                .channel(channel)
                .appKey(appKey)
                .maskedPrincipal(PrincipalMasker.mask(channel, openId))
                .nickname(verifiedIdentity.getNickname())
                .avatar(verifiedIdentity.getAvatar())
                .boundAt(existing != null && existing.getBindTime() != null ? existing.getBindTime().toInstant() : now)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeBinding(SysUser currentUser, String channel, String appKey, AuthContext context) {
        if (currentUser == null || currentUser.getUserId() == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "当前用户未登录");
        }
        String normalizedChannel = normalizeChannel(channel);
        String resolvedAppKey = resolvedAppKey(appKey);
        String userKey = String.valueOf(currentUser.getUserId());

        String lockToken = stateStore.tryAcquireRegisterLock(UNBIND_LOCK_CHANNEL, userKey, UNBIND_LOCK_TTL)
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.CONCURRENT_AUTH_LOCKED,
                        "正在处理渠道解绑，请勿重复提交"));
        try {
            List<AuthChannelBinding> bindings = findBindings(currentUser, context);
            Set<String> remainingKeys = new HashSet<>();
            for (AuthChannelBinding binding : bindings) {
                String itemChannel = normalizeChannel(binding.getChannel());
                String itemAppKey = binding.resolvedAppKey();
                if (!itemChannel.equals(normalizedChannel) || !itemAppKey.equals(resolvedAppKey)) {
                    remainingKeys.add(itemChannel + "\0" + itemAppKey);
                }
            }
            if (remainingKeys.isEmpty()) {
                throw new MultiAuthException(
                        AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL,
                        "至少需保留一种可用登录方式，无法解绑最后一个渠道");
            }
            userAuthMapper.deleteByUserIdAndChannel(currentUser.getUserId(), normalizedChannel, resolvedAppKey);
        } finally {
            stateStore.releaseRegisterLock(UNBIND_LOCK_CHANNEL, userKey, lockToken);
        }
    }

    private AuthChannelBinding saveInitialPassword(
            SysUser fresh,
            AuthIdentity verifiedIdentity,
            String rawCredential,
            String appKey) {
        if (StringUtils.isNotEmpty(fresh.getPassword())) {
            throw new MultiAuthException(
                    AuthErrorCode.IDENTITY_ALREADY_BOUND,
                    "当前账号已设置登录密码，请通过修改密码功能变更");
        }
        String targetUsername = verifiedIdentity.getPrincipalId();
        if (StringUtils.isNotEmpty(targetUsername) && !targetUsername.equals(fresh.getUserName())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "请使用当前登录账号设置初始密码");
        }
        if (StringUtils.isEmpty(rawCredential)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "登录密码不能为空");
        }
        userService.resetUserPwd(fresh.getUserId(), SecurityUtils.encryptPassword(rawCredential));
        return AuthChannelBinding.builder()
                .channel(PASSWORD_CHANNEL)
                .appKey(appKey)
                .maskedPrincipal(fresh.getUserName())
                .boundAt(Instant.now())
                .build();
    }

    private void syncHostProfileContact(SysUser fresh, String channel, AuthIdentity identity) {
        if ("sms".equals(channel) && StringUtils.isNotEmpty(identity.getPhone())) {
            String phone = clip(identity.getPhone().trim(), 11);
            if (!phone.equals(fresh.getPhonenumber())) {
                fresh.setPhonenumber(phone);
                if (!userService.checkPhoneUnique(fresh)) {
                    throw new MultiAuthException(AuthErrorCode.IDENTITY_ALREADY_BOUND, "该手机号码已被其他账号使用");
                }
                if (fresh.getDeptId() == null) {
                    fresh.setDeptId(0L);
                }
                userService.updateUserProfile(fresh);
            }
        } else if ("email".equals(channel) && StringUtils.isNotEmpty(identity.getEmail())) {
            String email = clip(identity.getEmail().trim(), 50);
            if (!email.equalsIgnoreCase(StringUtils.nvl(fresh.getEmail(), ""))) {
                fresh.setEmail(email);
                if (!userService.checkEmailUnique(fresh)) {
                    throw new MultiAuthException(AuthErrorCode.IDENTITY_ALREADY_BOUND, "该邮箱账号已被其他账号使用");
                }
                if (fresh.getDeptId() == null) {
                    fresh.setDeptId(0L);
                }
                userService.updateUserProfile(fresh);
            }
        }
    }

    private static void applyIdentityAttributes(SysUserAuth target, AuthIdentity identity) {
        target.setUnionId(identity.getUnionId());
        target.setNickname(clip(identity.getNickname(), 100));
        target.setAvatar(clip(identity.getAvatar(), 500));
        if (identity.getRawAttributes() != null && !identity.getRawAttributes().isEmpty()) {
            target.setRawJson(JSON.toJSONString(identity.getRawAttributes()));
        }
    }

    private static String normalizeChannel(String channel) {
        return channel == null ? "" : channel.trim().toLowerCase(Locale.ROOT);
    }

    private static String resolvedAppKey(String appKey) {
        return StringUtils.isNotEmpty(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    private static String clip(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}

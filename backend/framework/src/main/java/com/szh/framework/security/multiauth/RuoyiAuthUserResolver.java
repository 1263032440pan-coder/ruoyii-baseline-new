package com.szh.framework.security.multiauth;

import com.alibaba.fastjson2.JSON;
import com.szh.common.constant.UserConstants;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.StringUtils;
import com.szh.system.domain.SysUserAuth;
import com.szh.system.mapper.SysUserAuthMapper;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * 宿主侧单向实现 Starter 核心 SPI {@link AuthUserResolver}：
 * 负责将标准身份 {@link AuthIdentity} 映射至 RuoYi 的 {@code sys_user} 与 {@code sys_user_auth}。
 */
@Component
public class RuoyiAuthUserResolver implements AuthUserResolver<SysUser> {

    private static final String PASSWORD_CHANNEL = "password";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ISysUserService userService;
    private final SysUserAuthMapper userAuthMapper;
    private final RuoyiMultiAuthProperties hostProperties;

    public RuoyiAuthUserResolver(
            ISysUserService userService,
            SysUserAuthMapper userAuthMapper,
            RuoyiMultiAuthProperties hostProperties) {
        this.userService = userService;
        this.userAuthMapper = userAuthMapper;
        this.hostProperties = hostProperties;
    }

    @Override
    public Optional<SysUser> findUser(AuthIdentity identity, AuthContext context) {
        if (identity == null || StringUtils.isEmpty(identity.getPrincipalId())) {
            return Optional.empty();
        }
        String channel = identity.getChannel();
        String appKey = resolvedAppKey(identity.getAppKey());
        if (PASSWORD_CHANNEL.equals(channel)) {
            return Optional.ofNullable(userService.selectUserByUserName(identity.getPrincipalId()));
        }

        SysUserAuth binding = userAuthMapper.selectByChannelAndOpenId(channel, appKey, identity.getPrincipalId());
        if (binding == null && StringUtils.isNotEmpty(identity.getUnionId())) {
            SysUserAuth unionBinding = userAuthMapper.selectByChannelAndUnionId(channel, identity.getUnionId());
            if (unionBinding != null) {
                binding = createBindingIdempotently(unionBinding.getUserId(), identity, appKey);
            }
        }
        if (binding == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userService.selectUserById(binding.getUserId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser registerUser(AuthIdentity identity, AuthRegisterPayload payload, AuthContext context) {
        if (identity == null || StringUtils.isEmpty(identity.getPrincipalId())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "注册身份信息不完整");
        }
        String channel = identity.getChannel();
        String appKey = resolvedAppKey(identity.getAppKey());

        if (!PASSWORD_CHANNEL.equals(channel)) {
            SysUserAuth existingBinding = userAuthMapper.selectByChannelAndOpenId(
                    channel, appKey, identity.getPrincipalId());
            if (existingBinding != null) {
                SysUser existingUser = userService.selectUserById(existingBinding.getUserId());
                if (existingUser != null) {
                    return existingUser;
                }
            }
        }

        SysUser user = buildNewSysUser(identity, payload, context, channel, appKey);
        userService.insertUser(user);

        if (!PASSWORD_CHANNEL.equals(channel)) {
            createBindingIdempotently(user.getUserId(), identity, appKey);
        }

        SysUser hydrated = userService.selectUserById(user.getUserId());
        return hydrated != null ? hydrated : user;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser bindUser(AuthIdentity pendingIdentity, AuthBindPayload payload, AuthContext context) {
        if (pendingIdentity == null || StringUtils.isEmpty(pendingIdentity.getPrincipalId())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "待绑定身份信息不完整");
        }
        if (payload == null || StringUtils.isEmpty(payload.getPrincipal())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "绑定目标账号不能为空");
        }

        SysUser targetUser = userService.selectUserByUserName(payload.getPrincipal().trim());
        if (targetUser == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "待绑定的系统账号不存在");
        }

        String appKey = resolvedAppKey(pendingIdentity.getAppKey());
        createBindingIdempotently(targetUser.getUserId(), pendingIdentity, appKey);
        SysUser hydrated = userService.selectUserById(targetUser.getUserId());
        return hydrated != null ? hydrated : targetUser;
    }

    private SysUser buildNewSysUser(
            AuthIdentity identity,
            AuthRegisterPayload payload,
            AuthContext context,
            String channel,
            String appKey) {
        SysUser user = new SysUser();
        String username = resolveUniqueUsername(identity, channel, appKey);
        String nickname = firstNonEmpty(
                payload != null ? payload.getNickname() : null,
                identity.getNickname(),
                username);
        String avatar = firstNonEmpty(
                payload != null ? payload.getAvatar() : null,
                identity.getAvatar(),
                "");

        user.setUserName(username);
        user.setNickName(clip(nickname, UserConstants.USERNAME_MAX_LENGTH));
        user.setDeptId(hostProperties.getDefaultDeptId());

        List<Long> defaultRoleIds = hostProperties.getDefaultRoleIds();
        if (defaultRoleIds != null && !defaultRoleIds.isEmpty()) {
            user.setRoleIds(defaultRoleIds.toArray(Long[]::new));
        }

        if (StringUtils.isNotEmpty(identity.getPhone())) {
            user.setPhonenumber(clip(identity.getPhone(), 11));
        }
        if (StringUtils.isNotEmpty(identity.getEmail())) {
            user.setEmail(clip(identity.getEmail(), 50));
        }
        if (StringUtils.isNotEmpty(avatar)) {
            user.setAvatar(clip(avatar, 100));
        }

        String decryptedPassword = context != null
                ? context.getAttribute(RuoyiPasswordAuthenticator.ATTR_DECRYPTED_PASSWORD, String.class)
                : null;
        String rawCredential = StringUtils.isNotEmpty(decryptedPassword)
                ? decryptedPassword
                : (payload != null ? payload.getCredential() : null);
        if (PASSWORD_CHANNEL.equals(channel) && StringUtils.isNotEmpty(rawCredential)) {
            user.setPassword(SecurityUtils.encryptPassword(rawCredential));
            user.setPwdUpdateDate(new Date());
            user.setCreateBy(username);
        } else {
            // 免密注册用户不设置初始登录密码，并保持 pwdUpdateDate 为 null 以便 getInfo 识别免密状态
            user.setPassword("");
            user.setPwdUpdateDate(null);
            user.setCreateBy("multi-auth");
            user.setRemark("multi-auth:" + channel);
        }
        user.setStatus("0");
        user.setDelFlag("0");
        return user;
    }

    private String resolveUniqueUsername(AuthIdentity identity, String channel, String appKey) {
        if (PASSWORD_CHANNEL.equals(channel)) {
            String candidate = clip(identity.getPrincipalId().trim(), UserConstants.USERNAME_MAX_LENGTH);
            SysUser probe = new SysUser();
            probe.setUserName(candidate);
            if (!userService.checkUserNameUnique(probe)) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "账号已存在: " + candidate);
            }
            return candidate;
        }

        String prefix = channelPrefix(channel);
        String hash = shortSha256Hex(channel + ":" + appKey + ":" + identity.getPrincipalId());
        String base = clip(prefix + hash.substring(0, 12), UserConstants.USERNAME_MAX_LENGTH);
        SysUser probe = new SysUser();
        probe.setUserName(base);
        if (userService.checkUserNameUnique(probe)) {
            return base;
        }
        for (int i = 0; i < 5; i++) {
            String suffix = "_" + Integer.toHexString(RANDOM.nextInt(0x10000));
            String candidate = clip(base, UserConstants.USERNAME_MAX_LENGTH - suffix.length()) + suffix;
            probe.setUserName(candidate);
            if (userService.checkUserNameUnique(probe)) {
                return candidate;
            }
        }
        throw new MultiAuthException(AuthErrorCode.CONCURRENT_AUTH_LOCKED, "无法生成唯一账号名，请重试");
    }

    private SysUserAuth createBindingIdempotently(Long userId, AuthIdentity identity, String appKey) {
        SysUserAuth auth = new SysUserAuth();
        auth.setUserId(userId);
        auth.setChannel(identity.getChannel());
        auth.setAppKey(appKey);
        auth.setOpenId(identity.getPrincipalId());
        auth.setUnionId(identity.getUnionId());
        auth.setNickname(clip(identity.getNickname(), 100));
        auth.setAvatar(clip(identity.getAvatar(), 500));
        if (identity.getRawAttributes() != null && !identity.getRawAttributes().isEmpty()) {
            auth.setRawJson(JSON.toJSONString(identity.getRawAttributes()));
        }
        auth.setBindTime(new Date());
        try {
            userAuthMapper.insertUserAuth(auth);
            return auth;
        } catch (DuplicateKeyException ex) {
            return userAuthMapper.selectByChannelAndOpenId(
                    identity.getChannel(), appKey, identity.getPrincipalId());
        }
    }

    private static String channelPrefix(String channel) {
        if ("wechat-mp".equals(channel)) {
            return "wx_";
        }
        if ("sms".equals(channel)) {
            return "sms_";
        }
        if ("email".equals(channel)) {
            return "em_";
        }
        String sanitized = channel == null ? "ext" : channel.replaceAll("[^a-zA-Z0-9]", "");
        return clip(sanitized, 6) + "_";
    }

    private static String shortSha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private static String resolvedAppKey(String appKey) {
        return StringUtils.isNotEmpty(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    private static String firstNonEmpty(String... values) {
        for (String val : values) {
            if (StringUtils.isNotEmpty(val)) {
                return val.trim();
            }
        }
        return "";
    }

    private static String clip(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}

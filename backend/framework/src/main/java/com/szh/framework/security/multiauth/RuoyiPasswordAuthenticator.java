package com.szh.framework.security.multiauth;

import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.enums.UserStatus;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.MessageUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.password.PasswordStrengthUtils;
import com.szh.common.utils.sign.RsaUtils;
import com.szh.framework.web.service.RsaKeyService;
import com.szh.framework.web.service.SysPasswordService;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 宿主侧单向实现 {@link PasswordAuthenticator}：
 * 复用 {@link RsaKeyService} 可选 RSA 解密及 {@link SysPasswordService} 重试锁定/BCrypt 校验。
 */
@Component
public class RuoyiPasswordAuthenticator implements PasswordAuthenticator<SysUser> {

    public static final String ATTR_ENCRYPTED = "encrypted";
    public static final String ATTR_RSA_UUID = "rsaUuid";
    public static final String ATTR_DECRYPTED_PASSWORD = "multi_auth.decrypted_password";

    private final ISysUserService userService;
    private final SysPasswordService passwordService;
    private final RsaKeyService rsaKeyService;

    @Value("${login.allow-plain-password:false}")
    private boolean allowPlainPassword;

    public RuoyiPasswordAuthenticator(
            ISysUserService userService,
            SysPasswordService passwordService,
            RsaKeyService rsaKeyService) {
        this.userService = userService;
        this.passwordService = passwordService;
        this.rsaKeyService = rsaKeyService;
    }

    @Override
    public SysUser authenticate(String username, String rawPassword, AuthContext context) {
        String plainPassword = resolvePlainPassword(rawPassword, context);
        SysUser user = userService.selectUserByUserName(username);
        if (user == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.not.exists"));
        }
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.password.delete"));
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, MessageUtils.message("user.blocked"));
        }
        if (StringUtils.isEmpty(user.getPassword())) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "该账号未设置密码，请使用原三方渠道登录");
        }
        try {
            passwordService.validateRawPassword(user, plainPassword);
        } catch (ServiceException ex) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, ex.getMessage(), ex);
        } catch (RuntimeException ex) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, ex.getMessage(), ex);
        }
        return user;
    }

    @Override
    public void validateForRegister(String username, String rawPassword, AuthContext context) {
        String plainPassword = resolvePlainPassword(rawPassword, context);
        String reason = PasswordStrengthUtils.validatePassword(plainPassword, username);
        if (reason != null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, reason);
        }
        if (context != null) {
            context.putAttribute(ATTR_DECRYPTED_PASSWORD, plainPassword);
        }
    }

    private String resolvePlainPassword(String rawPassword, AuthContext context) {
        Boolean encrypted = context != null ? context.getAttribute(ATTR_ENCRYPTED, Boolean.class) : null;
        String rsaUuid = context != null ? context.getAttribute(ATTR_RSA_UUID, String.class) : null;
        if (Boolean.TRUE.equals(encrypted)) {
            if (StringUtils.isEmpty(rsaUuid)) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "缺少 RSA 密钥标识");
            }
            String privateKey = rsaKeyService.getPrivateKey(rsaUuid);
            if (privateKey == null) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "RSA 密钥已过期，请刷新后重试");
            }
            try {
                return RsaUtils.decryptByPrivateKey(rawPassword, privateKey);
            } catch (Exception ex) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "密码解密失败，请重试", ex);
            } finally {
                rsaKeyService.deletePrivateKey(rsaUuid);
            }
        }
        if (!allowPlainPassword && rsaKeyService != null && rsaKeyService.isRsaEnabled()) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "系统已启用密码加密传输，不支持明文登录");
        }
        return rawPassword;
    }
}

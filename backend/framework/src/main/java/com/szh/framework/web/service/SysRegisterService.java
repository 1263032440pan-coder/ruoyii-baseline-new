package com.szh.framework.web.service;

import com.szh.common.constant.CacheConstants;
import com.szh.common.constant.Constants;
import com.szh.common.constant.UserConstants;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.domain.model.RegisterBody;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.exception.user.CaptchaException;
import com.szh.common.exception.user.CaptchaExpireException;
import com.szh.common.utils.DateUtils;
import com.szh.common.utils.MessageUtils;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.password.PasswordStrengthUtils;
import com.szh.framework.manager.AsyncManager;
import com.szh.framework.manager.factory.AsyncFactory;
import com.szh.system.service.ISysConfigService;
import com.szh.system.service.ISysUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 注册校验方法
 *
 * @author admin
 */
@Component
public class SysRegisterService {
    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysConfigService configService;

    @Autowired
    private RedisCache redisCache;

    /**
     * 注册
     */
    public String register(RegisterBody registerBody) {
        String msg = "", username = registerBody.getUsername(), password = registerBody.getPassword();
        SysUser sysUser = new SysUser();
        sysUser.setUserName(username);

        // 验证码开关
        boolean captchaEnabled = configService.selectCaptchaEnabled();
        if (captchaEnabled) {
            validateCaptcha(username, registerBody.getCode(), registerBody.getUuid());
        }

        if (StringUtils.isEmpty(username)) {
            msg = "用户名不能为空";
        } else if (StringUtils.isEmpty(password)) {
            msg = "用户密码不能为空";
        } else if (username.length() < UserConstants.USERNAME_MIN_LENGTH
                || username.length() > UserConstants.USERNAME_MAX_LENGTH) {
            msg = "账户长度必须在2到20个字符之间";
        } else {
            String pwdReason = PasswordStrengthUtils.validatePassword(password, username);
            if (pwdReason != null) {
                msg = pwdReason;
            } else if (!userService.checkUserNameUnique(sysUser)) {
                msg = "保存用户'" + username + "'失败，注册账号已存在";
            } else {
                sysUser.setNickName(username);
                sysUser.setPwdUpdateDate(DateUtils.getNowDate());
                sysUser.setPassword(SecurityUtils.encryptPassword(password));
                boolean regFlag = userService.registerUser(sysUser);
                if (!regFlag) {
                    msg = "注册失败,请联系系统管理人员";
                } else {
                    AsyncManager.me().execute(AsyncFactory.recordLogininfor(username, Constants.REGISTER, MessageUtils.message("user.register.success")));
                }
            }
        }
        return msg;
    }

    /**
     * 校验验证码
     *
     * @param username 用户名
     * @param code     验证码
     * @param uuid     唯一标识
     * @return 结果
     */
    public void validateCaptcha(String username, String code, String uuid) {
        String verifyKey = CacheConstants.CAPTCHA_CODE_KEY + StringUtils.nvl(uuid, "");
        String captcha = redisCache.getCacheObject(verifyKey);
        redisCache.deleteObject(verifyKey);
        if (captcha == null) {
            throw new CaptchaExpireException();
        }
        if (!code.equalsIgnoreCase(captcha)) {
            throw new CaptchaException();
        }
    }
}

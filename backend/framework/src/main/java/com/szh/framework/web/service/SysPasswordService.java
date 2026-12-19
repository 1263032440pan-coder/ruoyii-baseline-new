package com.szh.framework.web.service;

import com.szh.common.constant.CacheConstants;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.redis.RedisCache;
import com.szh.common.exception.user.UserPasswordNotMatchException;
import com.szh.common.exception.user.UserPasswordRetryLimitExceedException;
import com.szh.common.utils.SecurityUtils;
import com.szh.framework.security.context.AuthenticationContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 登录密码方法
 *
 * @author admin
 */
@Component
public class SysPasswordService {
    @Autowired
    private RedisCache redisCache;

    @Value(value = "${user.password.maxRetryCount}")
    private int maxRetryCount;

    @Value(value = "${user.password.lockTime}")
    private int lockTime;

    /**
     * 登录账户密码错误次数缓存键名
     *
     * @param username 用户名
     * @return 缓存键key
     */
    private String getCacheKey(String username) {
        return CacheConstants.PWD_ERR_CNT_KEY + username;
    }

    public void validate(SysUser user) {
        Authentication usernamePasswordAuthenticationToken = AuthenticationContextHolder.getContext();
        String username = usernamePasswordAuthenticationToken.getName();
        String password = usernamePasswordAuthenticationToken.getCredentials().toString();
        validateInternal(user, username, password);
    }

    /**
     * 不依赖 {@link AuthenticationContextHolder} 直接校验明文密码并沿用锁定计数策略。
     */
    public void validateRawPassword(SysUser user, String rawPassword) {
        validateInternal(user, user.getUserName(), rawPassword);
    }

    private void validateInternal(SysUser user, String username, String rawPassword) {
        Integer retryCount = redisCache.getCacheObject(getCacheKey(username));

        if (retryCount == null) {
            retryCount = 0;
        }

        if (retryCount >= Integer.valueOf(maxRetryCount).intValue()) {
            throw new UserPasswordRetryLimitExceedException(maxRetryCount, lockTime);
        }

        if (!matches(user, rawPassword)) {
            retryCount = retryCount + 1;
            redisCache.setCacheObject(getCacheKey(username), retryCount, lockTime, TimeUnit.MINUTES);
            throw new UserPasswordNotMatchException();
        } else {
            clearLoginRecordCache(username);
        }
    }

    public boolean matches(SysUser user, String rawPassword) {
        if (user == null || rawPassword == null || user.getPassword() == null || user.getPassword().isEmpty()) {
            return false;
        }
        return SecurityUtils.matchesPassword(rawPassword, user.getPassword());
    }

    public void clearLoginRecordCache(String loginName) {
        if (redisCache.hasKey(getCacheKey(loginName))) {
            redisCache.deleteObject(getCacheKey(loginName));
        }
    }
}

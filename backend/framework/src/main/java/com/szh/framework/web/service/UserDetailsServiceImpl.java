package com.szh.framework.web.service;

import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.domain.model.LoginUser;
import com.szh.common.enums.UserStatus;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.MessageUtils;
import com.szh.common.utils.StringUtils;
import com.szh.system.service.ISysUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * 用户验证处理
 *
 * @author admin
 */
@Service
public class UserDetailsServiceImpl implements UserDetailsService {
    private static final Logger log = LoggerFactory.getLogger(UserDetailsServiceImpl.class);

    @Autowired
    private ISysUserService userService;

    @Autowired
    private SysPasswordService passwordService;

    @Autowired
    private SysPermissionService permissionService;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = userService.selectUserByUserName(username);
        if (StringUtils.isNull(user)) {
            log.info("登录用户：{} 不存在.", username);
            throw new ServiceException(MessageUtils.message("user.not.exists"));
        } else if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            log.info("登录用户：{} 已被删除.", username);
            throw new ServiceException(MessageUtils.message("user.password.delete"));
        } else if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
            log.info("登录用户：{} 已被停用.", username);
            throw new ServiceException(MessageUtils.message("user.blocked"));
        }

        passwordService.validate(user);

        return createLoginUser(user);
    }

    public UserDetails createLoginUser(SysUser user) {
        return new LoginUser(user.getUserId(), user.getDeptId(), user, permissionService.getMenuPermission(user));
    }

    /**
     * 免密装载登录会话（保留停用/删除校验及完整角色权限装载，供多渠道认证签发 Token 与开发辅助使用）。
     */
    public LoginUser loadLoginUserWithoutPassword(SysUser user) {
        if (StringUtils.isNull(user)) {
            throw new ServiceException(MessageUtils.message("user.not.exists"));
        } else if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            throw new ServiceException(MessageUtils.message("user.password.delete"));
        } else if (UserStatus.DISABLE.getCode().equals(user.getStatus())) {
            throw new ServiceException(MessageUtils.message("user.blocked"));
        }
        SysUser hydrated = user;
        if (hydrated.getRoles() == null && hydrated.getUserId() != null) {
            SysUser reloaded = userService.selectUserById(hydrated.getUserId());
            if (reloaded != null) {
                hydrated = reloaded;
            }
        }
        return (LoginUser) createLoginUser(hydrated);
    }

    /**
     * 按用户名装载登录会话（不参与密码校验），仅用于 Swagger 文档等开发辅助场景。
     */
    public LoginUser loadLoginUserForDocumentation(String username) {
        SysUser user = userService.selectUserByUserName(username);
        return loadLoginUserWithoutPassword(user);
    }
}

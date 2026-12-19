package com.szh.framework.security.multiauth;

import com.szh.common.constant.Constants;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.domain.model.LoginUser;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.DateUtils;
import com.szh.common.utils.MessageUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.ip.IpUtils;
import com.szh.framework.manager.AsyncManager;
import com.szh.framework.manager.factory.AsyncFactory;
import com.szh.framework.web.service.TokenService;
import com.szh.framework.web.service.UserDetailsServiceImpl;
import com.szh.system.service.ISysUserService;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;
import org.springframework.stereotype.Component;

/**
 * 宿主侧单向实现 Starter 核心 SPI {@link AuthTokenIssuer}：
 * 免密装载完整 {@link LoginUser}（含 roles/permissions），生成原生 RuoYi JWT 并记录渠道登录日志。
 */
@Component
public class RuoyiAuthTokenIssuer implements AuthTokenIssuer<SysUser, String> {

    private final UserDetailsServiceImpl userDetailsService;
    private final TokenService tokenService;
    private final ISysUserService userService;

    public RuoyiAuthTokenIssuer(
            UserDetailsServiceImpl userDetailsService,
            TokenService tokenService,
            ISysUserService userService) {
        this.userDetailsService = userDetailsService;
        this.tokenService = tokenService;
        this.userService = userService;
    }

    @Override
    public String issue(SysUser user, AuthIdentity identity, AuthContext context) {
        LoginUser loginUser;
        try {
            loginUser = userDetailsService.loadLoginUserWithoutPassword(user);
        } catch (ServiceException ex) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, ex.getMessage(), ex);
        }

        String channel = identity != null && StringUtils.isNotEmpty(identity.getChannel())
                ? identity.getChannel()
                : "unknown";
        String clientIp = context != null && StringUtils.isNotEmpty(context.getClientIp())
                ? context.getClientIp()
                : IpUtils.getIpAddr();

        userService.updateLoginInfo(loginUser.getUserId(), clientIp, DateUtils.getNowDate());
        AsyncManager.me().execute(AsyncFactory.recordLogininforWithChannel(
                loginUser.getUsername(),
                Constants.LOGIN_SUCCESS,
                MessageUtils.message("user.login.success"),
                channel));

        return tokenService.createToken(loginUser);
    }
}

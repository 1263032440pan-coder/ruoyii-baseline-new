package com.szh.web.controller.system;

import com.szh.common.constant.Constants;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.core.domain.entity.SysMenu;
import com.szh.common.core.domain.entity.SysUser;
import com.szh.common.core.domain.model.LoginBody;
import com.szh.common.core.domain.model.LoginUser;
import com.szh.common.core.domain.vo.RsaPublicKeyVO;
import com.szh.common.core.text.Convert;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.DateUtils;
import com.szh.common.utils.SecurityUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.sign.RsaUtils;
import com.szh.framework.web.service.RsaKeyService;
import com.szh.framework.web.service.SysLoginService;
import com.szh.framework.web.service.SysPermissionService;
import com.szh.framework.web.service.TokenService;
import com.szh.system.mapper.SysUserAuthMapper;
import com.szh.system.service.ISysConfigService;
import com.szh.system.service.ISysMenuService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * 登录验证
 *
 * @author admin
 */
@RestController
public class SysLoginController {
    @Autowired
    private SysLoginService loginService;

    @Autowired
    private ISysMenuService menuService;

    @Autowired
    private SysPermissionService permissionService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ISysConfigService configService;

    @Autowired
    private RsaKeyService rsaKeyService;

    @Autowired(required = false)
    private SysUserAuthMapper userAuthMapper;

    /**
     * 是否允许明文密码登录（生产环境必须关闭）
     */
    @Value("${login.allow-plain-password:false}")
    private boolean allowPlainPassword;

    /**
     * Token 有效期（分钟）
     */
    @Value("${token.expireTime}")
    private int tokenExpireTime;

    /**
     * Token Header 名称
     */
    @Value("${token.header}")
    private String tokenHeader;

    /**
     * 获取 RSA 公钥
     *
     * @return RsaPublicKeyVO { uuid, publicKey, enabled }
     */
    @GetMapping("/login/publicKey")
    public AjaxResult getPublicKey() {
        RsaPublicKeyVO rsaPublicKeyVO = rsaKeyService.generateAndStoreKeyPair();
        return AjaxResult.success(rsaPublicKeyVO);
    }

    /**
     * 登录方法
     *
     * @param loginBody 登录信息
     * @param response HTTP 响应（用于设置 Cookie）
     * @return 结果
     */
    @PostMapping("/login")
    public AjaxResult login(@RequestBody LoginBody loginBody, HttpServletResponse response) {
        AjaxResult ajax = AjaxResult.success();

        // 解密密码
        String password = decryptPassword(loginBody);

        // 生成令牌
        String token = loginService.login(loginBody.getUsername(), password, loginBody.getCode(),
                loginBody.getUuid());
        ajax.put(Constants.TOKEN, token);

        // 设置 Cookie，方便浏览器访问 Swagger
        setTokenCookie(response, token);

        return ajax;
    }

    /**
     * 解密密码
     *
     * @param loginBody 登录信息
     * @return 解密后的明文密码
     */
    private String decryptPassword(LoginBody loginBody) {
        String password = loginBody.getPassword();

        // 判断是否加密传输
        if (Boolean.TRUE.equals(loginBody.getEncrypted())) {
            // 从 Redis 获取私钥
            String rsaUuid = loginBody.getRsaUuid();
            if (StringUtils.isEmpty(rsaUuid)) {
                throw new ServiceException("缺少 RSA 密钥标识");
            }

            String privateKey = rsaKeyService.getPrivateKey(rsaUuid);
            if (privateKey == null) {
                throw new ServiceException("RSA 密钥已过期，请刷新页面重试");
            }

            try {
                // 解密密码
                password = RsaUtils.decryptByPrivateKey(password, privateKey);
            } catch (Exception e) {
                throw new ServiceException("密码解密失败，请重试");
            } finally {
                // 删除私钥（一次性使用）
                rsaKeyService.deletePrivateKey(rsaUuid);
            }
        } else {
            // 明文密码（生产环境禁止）
            if (!allowPlainPassword && rsaKeyService.isRsaEnabled()) {
                throw new ServiceException("系统已启用密码加密传输，不支持明文登录");
            }
        }

        return password;
    }

    /**
     * 获取用户信息
     *
     * @return 用户信息
     */
    @GetMapping("getInfo")
    public AjaxResult getInfo() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser user = loginUser.getUser();
        // 角色集合
        Set<String> roles = permissionService.getRolePermission(user);
        // 权限集合
        Set<String> permissions = permissionService.getMenuPermission(user);
        if (!loginUser.getPermissions().equals(permissions)) {
            loginUser.setPermissions(permissions);
            tokenService.refreshToken(loginUser);
        }
        boolean passwordless = isPasswordlessUser(user);
        AjaxResult ajax = AjaxResult.success();
        ajax.put("user", user);
        ajax.put("roles", roles);
        ajax.put("permissions", permissions);
        ajax.put("isDefaultModifyPwd", !passwordless && initPasswordIsModify(user.getPwdUpdateDate()));
        ajax.put("isPasswordExpired", !passwordless && passwordIsExpiration(user.getPwdUpdateDate()));
        return ajax;
    }

    private boolean isPasswordlessUser(SysUser user) {
        if (user == null) {
            return false;
        }
        if (StringUtils.isEmpty(user.getPassword())) {
            return true;
        }
        return user.getPwdUpdateDate() == null
                && user.getUserId() != null
                && userAuthMapper != null
                && userAuthMapper.countByUserId(user.getUserId()) > 0;
    }

    /**
     * 获取路由信息
     *
     * @return 路由信息
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters() {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        return AjaxResult.success(menuService.buildMenus(menus));
    }

    // 检查初始密码是否提醒修改
    public boolean initPasswordIsModify(Date pwdUpdateDate) {
        Integer initPasswordModify = Convert.toInt(configService.selectConfigByKey("sys.account.initPasswordModify"));
        return initPasswordModify != null && initPasswordModify == 1 && pwdUpdateDate == null;
    }

    // 检查密码是否过期
    public boolean passwordIsExpiration(Date pwdUpdateDate) {
        Integer passwordValidateDays = Convert.toInt(configService.selectConfigByKey("sys.account.passwordValidateDays"));
        if (passwordValidateDays != null && passwordValidateDays > 0) {
            if (StringUtils.isNull(pwdUpdateDate)) {
                // 如果从未修改过初始密码，直接提醒过期
                return true;
            }
            Date nowDate = DateUtils.getNowDate();
            return DateUtils.differentDaysByMillisecond(nowDate, pwdUpdateDate) > passwordValidateDays;
        }
        return false;
    }

    /**
     * 设置 Token Cookie（用于浏览器访问 Swagger）
     *
     * @param response HTTP 响应
     * @param token JWT token（不含 Bearer 前缀）
     */
    private void setTokenCookie(HttpServletResponse response, String token) {
        // Cookie 值不允许包含空格，所以不带 "Bearer " 前缀，只存储纯 token
        Cookie cookie = new Cookie(tokenHeader, token);
        cookie.setPath("/");
        cookie.setHttpOnly(true); // 防止 XSS 攻击
        cookie.setMaxAge(tokenExpireTime * 60); // 单位：秒
        // cookie.setSecure(true); // HTTPS 环境启用
        response.addCookie(cookie);
    }
}

package com.szh.web.controller.business;

import com.szh.common.constant.Constants;
import com.szh.common.core.domain.AjaxResult;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.ip.IpUtils;
import com.szh.framework.security.multiauth.RuoyiPasswordAuthenticator;
import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.AuthResultStatus;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 宿主侧多渠道认证薄层 Web 入口：统一包装返回 RuoYi {@link AjaxResult}，并按客户端类型控制 Cookie 写入。
 */
@Tag(name = "多渠道认证")
@RestController
@RequestMapping("/auth")
public class MultiAuthController {

    private static final String CLIENT_TYPE_PC = "pc";

    private final MultiAuthOperations multiAuthOperations;

    @Value("${token.header:Authorization}")
    private String tokenHeader;

    @Value("${token.expireTime:30}")
    private int tokenExpireTime;

    public MultiAuthController(MultiAuthOperations multiAuthOperations) {
        this.multiAuthOperations = multiAuthOperations;
    }

    @Operation(summary = "获取第三方 OAuth 授权跳转地址")
    @GetMapping("/oauth/url")
    public AjaxResult authorizeUrl(
            @RequestParam("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "redirectUri", required = false) String redirectUri,
            @RequestParam(value = "scope", required = false) String scope,
            HttpServletRequest httpRequest) {
        OAuthAuthorizeRequest request = new OAuthAuthorizeRequest();
        request.setChannel(channel);
        if (StringUtils.isNotEmpty(appKey)) {
            request.setAppKey(appKey);
        }
        request.setRedirectUri(redirectUri);
        request.setScope(scope);
        OAuthAuthorizeUrlResponse urlResponse = multiAuthOperations.authorizeUrl(
                request, buildContext(httpRequest, null));
        return AjaxResult.success(urlResponse);
    }

    @Operation(summary = "发送挑战验证码")
    @PostMapping("/challenge/send")
    public AjaxResult sendChallenge(
            @RequestBody ChallengeSendRequest request,
            HttpServletRequest httpRequest) {
        multiAuthOperations.sendChallenge(request, buildContext(httpRequest, null));
        return AjaxResult.success();
    }

    @Operation(summary = "多渠道统一登录")
    @PostMapping("/login")
    public AjaxResult login(
            @RequestBody AuthLoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthContext context = buildContext(httpRequest, request != null ? request.getExtras() : null);
        AuthResult<?> result = multiAuthOperations.login(request, context);
        return wrapAuthResult(result, context, httpResponse, true);
    }

    @Operation(summary = "多渠道统一注册或资料补全")
    @PostMapping("/register")
    public AjaxResult register(
            @RequestBody AuthRegisterPayload payload,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthContext context = buildContext(httpRequest, payload != null ? payload.getProfile() : null);
        AuthResult<?> result = multiAuthOperations.register(payload, context);
        return wrapAuthResult(result, context, httpResponse, true);
    }

    @Operation(summary = "凭过渡票据绑定已有系统账号")
    @PostMapping("/bind")
    public AjaxResult bind(
            @RequestBody AuthBindPayload payload,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthContext context = buildContext(httpRequest, payload != null ? payload.getExtras() : null);
        AuthResult<?> result = multiAuthOperations.bind(payload, context);
        return wrapAuthResult(result, context, httpResponse, true);
    }

    @Operation(summary = "第三方 OAuth 授权回调登录")
    @RequestMapping(value = "/callback/{channel}", method = {RequestMethod.GET, RequestMethod.POST})
    public AjaxResult callback(
            @PathVariable("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestBody(required = false) AuthLoginRequest bodyRequest,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthLoginRequest request = bodyRequest != null ? bodyRequest : new AuthLoginRequest();
        request.setChannel(channel);
        if (StringUtils.isNotEmpty(appKey)) {
            request.setAppKey(appKey);
        }
        if (StringUtils.isEmpty(request.getCredential()) && StringUtils.isNotEmpty(code)) {
            request.setCredential(code);
        }
        if (StringUtils.isEmpty(request.getState()) && StringUtils.isNotEmpty(state)) {
            request.setState(state);
        }
        AuthContext context = buildContext(httpRequest, request.getExtras());
        AuthResult<?> result = multiAuthOperations.login(request, context);
        // 第三方回调不写入浏览器 Cookie，仅返回 JSON token，防止同域 H5/后台串号
        return wrapAuthResult(result, context, httpResponse, false);
    }

    private AjaxResult wrapAuthResult(
            AuthResult<?> result,
            AuthContext context,
            HttpServletResponse response,
            boolean allowCookie) {
        AjaxResult ajax = AjaxResult.success(result);
        if (result != null
                && result.getStatus() == AuthResultStatus.AUTHENTICATED
                && result.getToken() != null) {
            String token = String.valueOf(result.getToken());
            ajax.put(Constants.TOKEN, token);
            if (allowCookie && CLIENT_TYPE_PC.equalsIgnoreCase(context.getClientType())) {
                writeTokenCookie(response, token);
            }
        }
        return ajax;
    }

    private void writeTokenCookie(HttpServletResponse response, String token) {
        Cookie cookie = new Cookie(tokenHeader, token);
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(Math.max(1, tokenExpireTime) * 60);
        response.addCookie(cookie);
    }

    private static AuthContext buildContext(HttpServletRequest request, Map<String, Object> extras) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (request != null) {
            Enumeration<String> headerNames = request.getHeaderNames();
            if (headerNames != null) {
                while (headerNames.hasMoreElements()) {
                    String name = headerNames.nextElement();
                    if (!"cookie".equalsIgnoreCase(name) && !"authorization".equalsIgnoreCase(name)) {
                        headers.put(name, request.getHeader(name));
                    }
                }
            }
        }
        AuthContext.Builder builder = AuthContext.builder()
                .clientIp(request != null ? IpUtils.getIpAddr(request) : "")
                .userAgent(request != null ? request.getHeader("User-Agent") : "")
                .clientType(request != null ? request.getHeader("X-Client-Type") : "")
                .headers(headers);
        if (extras != null) {
            Object encrypted = extras.get(RuoyiPasswordAuthenticator.ATTR_ENCRYPTED);
            if (encrypted instanceof Boolean b) {
                builder.putAttribute(RuoyiPasswordAuthenticator.ATTR_ENCRYPTED, b);
            } else if (encrypted != null) {
                builder.putAttribute(RuoyiPasswordAuthenticator.ATTR_ENCRYPTED, Boolean.parseBoolean(String.valueOf(encrypted)));
            }
            Object rsaUuid = extras.get(RuoyiPasswordAuthenticator.ATTR_RSA_UUID);
            if (rsaUuid != null) {
                builder.putAttribute(RuoyiPasswordAuthenticator.ATTR_RSA_UUID, String.valueOf(rsaUuid));
            }
        }
        return builder.build();
    }
}

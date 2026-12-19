package com.xzmobile.platform.multiauth.web;

import com.xzmobile.platform.multiauth.core.MultiAuthOperations;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * Aspect 5: Out-of-the-box REST entry points exposed under {@code ${multi-auth.web.base-path:/auth}}.
 */
@RestController
@RequestMapping("${multi-auth.web.base-path:/auth}")
public class MultiAuthController {

    private final MultiAuthOperations operations;

    public MultiAuthController(MultiAuthOperations operations) {
        this.operations = Objects.requireNonNull(operations, "operations must not be null");
    }

    @GetMapping("/oauth/url")
    public OAuthAuthorizeUrlResponse authorizeUrl(
            @RequestParam("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "redirectUri", required = false) String redirectUri,
            @RequestParam(value = "scope", required = false) String scope,
            HttpServletRequest httpRequest) {
        OAuthAuthorizeRequest request = new OAuthAuthorizeRequest();
        request.setChannel(channel);
        if (StringUtils.hasText(appKey)) {
            request.setAppKey(appKey);
        }
        request.setRedirectUri(redirectUri);
        request.setScope(scope);
        AuthContext context = AuthContextExtractor.from(httpRequest);
        return operations.authorizeUrl(request, context);
    }

    @PostMapping("/challenge/send")
    public ResponseEntity<Void> sendChallenge(
            @RequestBody ChallengeSendRequest request,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        operations.sendChallenge(request, context);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/login")
    public AuthResult<?> login(
            @RequestBody AuthLoginRequest request,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        return operations.login(request, context);
    }

    @PostMapping("/register")
    public AuthResult<?> register(
            @RequestBody AuthRegisterPayload payload,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        return operations.register(payload, context);
    }

    @PostMapping("/bind")
    public AuthResult<?> bind(
            @RequestBody AuthBindPayload payload,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        return operations.bind(payload, context);
    }

    @RequestMapping(value = "/callback/{channel}", method = {RequestMethod.GET, RequestMethod.POST})
    public AuthResult<?> callback(
            @PathVariable("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestBody(required = false) AuthLoginRequest bodyRequest,
            HttpServletRequest httpRequest) {
        AuthLoginRequest request = bodyRequest != null ? bodyRequest : new AuthLoginRequest();
        request.setChannel(channel);
        if (StringUtils.hasText(appKey)) {
            request.setAppKey(appKey);
        }
        if (!StringUtils.hasText(request.getCredential()) && StringUtils.hasText(code)) {
            request.setCredential(code);
        }
        if (!StringUtils.hasText(request.getState()) && StringUtils.hasText(state)) {
            request.setState(state);
        }
        AuthContext context = AuthContextExtractor.from(httpRequest);
        return operations.login(request, context);
    }
}

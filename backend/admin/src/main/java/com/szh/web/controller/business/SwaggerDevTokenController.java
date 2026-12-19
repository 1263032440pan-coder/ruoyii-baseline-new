package com.szh.web.controller.business;

import com.szh.common.constant.Constants;
import com.szh.common.core.domain.model.LoginUser;
import com.szh.framework.web.service.TokenService;
import com.szh.framework.web.service.UserDetailsServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开发环境：免密签发与当前系统一致的 JWT，供 Knife4j / Swagger 调试。
 */
@Tag(name = "Swagger-Token-开发辅助")
@RestController
@RequestMapping("/swagger/dev")
@ConditionalOnProperty(name = "swagger.dev-token.enabled", havingValue = "true")
public class SwaggerDevTokenController {

    @Autowired
    private UserDetailsServiceImpl userDetailsService;

    @Autowired
    private TokenService tokenService;

    @Operation(summary = "获取指定账号 JWT（免密）")
    @GetMapping(value = "/issue-token", produces = MediaType.APPLICATION_JSON_VALUE)
    public String issueToken(@RequestParam(defaultValue = "admin") String username) {
        LoginUser loginUser = userDetailsService.loadLoginUserForDocumentation(username);
        String jwt = tokenService.createToken(loginUser);
        return Constants.TOKEN_PREFIX + jwt;
    }

}

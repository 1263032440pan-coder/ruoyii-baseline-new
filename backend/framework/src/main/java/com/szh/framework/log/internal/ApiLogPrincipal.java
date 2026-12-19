package com.szh.framework.log.internal;

import com.szh.common.core.domain.model.LoginUser;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 从 SecurityContext 中获取用户名（不向业务抛异常）。
 */
public final class ApiLogPrincipal {

    private ApiLogPrincipal() {
    }

    public static String resolveUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return "";
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof LoginUser loginUser) {
            return loginUser.getUsername();
        }
        if (principal instanceof String s && !s.isBlank()) {
            return s;
        }
        return "";
    }
}

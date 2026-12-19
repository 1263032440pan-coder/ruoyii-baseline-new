package com.xzmobile.platform.multiauth.web;

import com.xzmobile.platform.multiauth.model.AuthContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Extracts standardized {@link AuthContext} metadata from incoming servlet requests.
 */
public final class AuthContextExtractor {

    private static final String HEADER_X_FORWARDED_FOR = "X-Forwarded-For";
    private static final String HEADER_X_REAL_IP = "X-Real-IP";
    private static final String HEADER_USER_AGENT = "User-Agent";
    private static final String HEADER_CLIENT_TYPE = "X-Client-Type";

    private AuthContextExtractor() {
    }

    public static AuthContext from(HttpServletRequest request) {
        if (request == null) {
            return AuthContext.empty();
        }
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames != null) {
            while (headerNames.hasMoreElements()) {
                String name = headerNames.nextElement();
                if (!"cookie".equalsIgnoreCase(name) && !"authorization".equalsIgnoreCase(name)) {
                    headers.put(name, request.getHeader(name));
                }
            }
        }
        return AuthContext.builder()
                .clientIp(resolveClientIp(request))
                .userAgent(request.getHeader(HEADER_USER_AGENT))
                .clientType(request.getHeader(HEADER_CLIENT_TYPE))
                .headers(headers)
                .build();
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String xff = request.getHeader(HEADER_X_FORWARDED_FOR);
        if (StringUtils.hasText(xff)) {
            for (String candidate : xff.split(",")) {
                String trimmed = candidate.trim();
                if (StringUtils.hasText(trimmed) && !"unknown".equalsIgnoreCase(trimmed)) {
                    return trimmed;
                }
            }
        }
        String realIp = request.getHeader(HEADER_X_REAL_IP);
        if (StringUtils.hasText(realIp) && !"unknown".equalsIgnoreCase(realIp.trim())) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}

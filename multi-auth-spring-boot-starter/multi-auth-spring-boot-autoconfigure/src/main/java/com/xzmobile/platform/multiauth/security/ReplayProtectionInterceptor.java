package com.xzmobile.platform.multiauth.security;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * Aspect 2: Request anti-replay interceptor mounted strictly on {@code ${multi-auth.web.base-path}/**}.
 * Validates {@code X-Timestamp} and one-time {@code X-Nonce} on mutating requests while exempting
 * OAuth redirect/callback routes protected by one-time {@code state}.
 */
public class ReplayProtectionInterceptor implements HandlerInterceptor {

    public static final String HEADER_TIMESTAMP = "X-Timestamp";
    public static final String HEADER_NONCE = "X-Nonce";

    private static final int MIN_NONCE_LENGTH = 8;
    private static final int MAX_NONCE_LENGTH = 128;
    private static final Set<String> EXEMPT_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final AuthStateStore stateStore;
    private final MultiAuthProperties properties;

    public ReplayProtectionInterceptor(AuthStateStore stateStore, MultiAuthProperties properties) {
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        MultiAuthProperties.SecurityProperties security = properties.getSecurity();
        if (!security.isReplayEnabled()) {
            return true;
        }

        String method = request.getMethod();
        if (method != null && EXEMPT_METHODS.contains(method.toUpperCase())) {
            return true;
        }

        String requestUri = request.getRequestURI();
        if (requestUri != null && requestUri.contains("/callback/")) {
            return true;
        }

        String timestampHeader = request.getHeader(HEADER_TIMESTAMP);
        String nonceHeader = request.getHeader(HEADER_NONCE);
        if (!StringUtils.hasText(timestampHeader) || !StringUtils.hasText(nonceHeader)) {
            throw new MultiAuthException(
                    AuthErrorCode.REPLAY_REJECTED,
                    "Missing required anti-replay headers X-Timestamp or X-Nonce");
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            throw new MultiAuthException(
                    AuthErrorCode.REPLAY_REJECTED,
                    "Invalid X-Timestamp header format");
        }

        long windowMillis = Math.max(1L, security.getReplayWindowSeconds()) * 1000L;
        long delta = Math.abs(System.currentTimeMillis() - timestamp);
        if (delta > windowMillis) {
            throw new MultiAuthException(
                    AuthErrorCode.REPLAY_REJECTED,
                    "Request timestamp is outside the allowed replay window");
        }

        String nonce = nonceHeader.trim();
        if (nonce.length() < MIN_NONCE_LENGTH || nonce.length() > MAX_NONCE_LENGTH) {
            throw new MultiAuthException(
                    AuthErrorCode.REPLAY_REJECTED,
                    "Invalid X-Nonce header length");
        }

        long nonceTtlSeconds = Math.max(1L, security.getNonceTtlSeconds());
        boolean marked = stateStore.markNonceIfAbsent(nonce, Duration.ofSeconds(nonceTtlSeconds));
        if (!marked) {
            throw new MultiAuthException(
                    AuthErrorCode.REPLAY_REJECTED,
                    "Duplicate X-Nonce detected, replay request rejected");
        }

        return true;
    }
}

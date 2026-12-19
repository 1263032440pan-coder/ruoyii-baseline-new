package com.xzmobile.platform.multiauth.http;

import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * Masks sensitive authentication parameters and JSON fields with {@code ***}.
 */
public final class SensitiveDataMasker {

    private static final int MAX_LOG_BODY_LENGTH = 4096;

    private static final String SENSITIVE_NAMES =
            "secret|appsecret|app_secret|code|access_token|refresh_token|session_key|password|token|client_secret|key|apikey|api_key|mac|secretkey|secret_key|templateparam";

    private static final Pattern QUERY_PARAM_PATTERN = Pattern.compile(
            "(?i)([?&](?:" + SENSITIVE_NAMES + ")=)([^&#]*)");

    private static final Pattern EMBEDDED_QUERY_PARAM_PATTERN = Pattern.compile(
            "(?i)([?&](?:" + SENSITIVE_NAMES + ")=)([^&#\\s\"']*)");

    private static final Pattern FORM_BODY_PATTERN = Pattern.compile(
            "(?i)((?:^|&)(?:" + SENSITIVE_NAMES + ")=)([^&\\s]*)");

    private static final Pattern JSON_FIELD_PATTERN = Pattern.compile(
            "(?i)(\"(?:" + SENSITIVE_NAMES + ")\"\\s*:\\s*\")([^\"]*)(\")");

    private SensitiveDataMasker() {
    }

    public static String maskUrl(URI uri) {
        if (uri == null) {
            return "";
        }
        return maskUrl(uri.toString());
    }

    public static String maskUrl(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        return QUERY_PARAM_PATTERN.matcher(url).replaceAll("$1***");
    }

    public static String maskBody(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String masked = JSON_FIELD_PATTERN.matcher(body).replaceAll("$1***$3");
        masked = FORM_BODY_PATTERN.matcher(masked).replaceAll("$1***");
        masked = EMBEDDED_QUERY_PARAM_PATTERN.matcher(masked).replaceAll("$1***");
        if (masked.length() > MAX_LOG_BODY_LENGTH) {
            return masked.substring(0, MAX_LOG_BODY_LENGTH) + "...(truncated)";
        }
        return masked;
    }
}

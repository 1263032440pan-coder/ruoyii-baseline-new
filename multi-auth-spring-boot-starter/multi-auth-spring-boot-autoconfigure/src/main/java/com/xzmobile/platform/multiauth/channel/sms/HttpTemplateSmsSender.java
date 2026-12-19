package com.xzmobile.platform.multiauth.channel.sms;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generic configurable HTTP template SMS sender ({@code http}) supporting providers such as
 * Spug, APISpace, Juhe, and internal SMS HTTP gateways with context-aware escaping.
 */
public class HttpTemplateSmsSender implements SmsSenderStrategy {

    public static final String PROVIDER = "http";

    private static final String DEFAULT_METHOD = "POST";
    private static final String DEFAULT_CONTENT_TYPE = MediaType.APPLICATION_JSON_VALUE;
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
            "\\{(phone|code|scene|appKey|ttlMinutes|signName|templateCode)}");

    private final MultiAuthHttpExecutor httpExecutor;
    private final MultiAuthProperties properties;
    private final ObjectMapper objectMapper;

    public HttpTemplateSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties) {
        this.httpExecutor = Objects.requireNonNull(httpExecutor, "httpExecutor must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.objectMapper = new ObjectMapper();
        this.objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    @Override
    public boolean supports(String provider) {
        return StringUtils.hasText(provider) && PROVIDER.equalsIgnoreCase(provider.trim());
    }

    @Override
    public void send(String appKey, String phone, String code, String scene) {
        MultiAuthProperties.SmsProperties smsProps = properties.getChannels().getSms();
        Map<String, MultiAuthProperties.SmsChannelProperties> apps = smsProps.getApps();
        MultiAuthProperties.SmsChannelProperties appProps = apps != null ? apps.get(appKey) : null;

        MultiAuthProperties.HttpSmsProperties globalCfg = smsProps.getHttp();
        MultiAuthProperties.HttpSmsProperties appCfg = appProps != null ? appProps.getHttp() : null;

        String urlTemplate = firstNonBlank(
                appCfg != null ? appCfg.getUrl() : null,
                globalCfg != null ? globalCfg.getUrl() : null,
                null);
        String method = firstNonBlank(
                appCfg != null ? appCfg.getMethod() : null,
                globalCfg != null ? globalCfg.getMethod() : null,
                DEFAULT_METHOD).toUpperCase(Locale.ROOT);
        String contentType = firstNonBlank(
                appCfg != null ? appCfg.getContentType() : null,
                globalCfg != null ? globalCfg.getContentType() : null,
                DEFAULT_CONTENT_TYPE);
        String bodyTemplate = firstNonBlankRaw(
                appCfg != null ? appCfg.getBodyTemplate() : null,
                globalCfg != null ? globalCfg.getBodyTemplate() : null,
                null);
        String successJsonPath = firstNonBlank(
                appCfg != null ? appCfg.getSuccessJsonPath() : null,
                globalCfg != null ? globalCfg.getSuccessJsonPath() : null,
                null);
        String successExpectedValue = firstNonBlankRaw(
                appCfg != null ? appCfg.getSuccessExpectedValue() : null,
                globalCfg != null ? globalCfg.getSuccessExpectedValue() : null,
                null);

        if (!StringUtils.hasText(urlTemplate)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "HTTP SMS url is not configured");
        }
        if (!"POST".equals(method) && !"GET".equals(method)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Unsupported HTTP SMS method: " + method);
        }

        String signName = firstNonBlank(
                appProps != null ? appProps.getSignName() : null,
                smsProps.getSignName(),
                "");
        String templateCode = firstNonBlank(
                appProps != null ? appProps.getTemplateCode() : null,
                smsProps.getTemplateCode(),
                "");
        long ttlMinutes = Math.max(1L, (properties.getSecurity().getCodeTtlSeconds() + 59L) / 60L);

        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("phone", nonNullOrEmpty(phone));
        variables.put("code", nonNullOrEmpty(code));
        variables.put("scene", nonNullOrEmpty(scene));
        variables.put("appKey", nonNullOrEmpty(appKey));
        variables.put("ttlMinutes", String.valueOf(ttlMinutes));
        variables.put("signName", signName);
        variables.put("templateCode", templateCode);

        URI renderedUri = parseRenderedUri(renderUrl(urlTemplate, variables));

        Map<String, String> mergedHeaders = new LinkedHashMap<>();
        if (globalCfg != null && globalCfg.getHeaders() != null) {
            mergedHeaders.putAll(globalCfg.getHeaders());
        }
        if (appCfg != null && appCfg.getHeaders() != null) {
            mergedHeaders.putAll(appCfg.getHeaders());
        }
        Map<String, String> renderedHeaders = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : mergedHeaders.entrySet()) {
            if (StringUtils.hasText(entry.getKey()) && entry.getValue() != null) {
                renderedHeaders.put(entry.getKey().trim(), renderHeaderValue(entry.getValue(), variables));
            }
        }

        String renderedBody = bodyTemplate != null ? renderBody(bodyTemplate, contentType, variables) : null;
        MediaType parsedContentType = parseMediaType(contentType);

        String responseBody;
        try {
            responseBody = httpExecutor.execute("sms", client -> {
                if ("GET".equals(method)) {
                    RestClient.RequestHeadersSpec<?> spec = client.get().uri(renderedUri);
                    renderedHeaders.forEach(spec::header);
                    return spec.retrieve().body(String.class);
                }
                RestClient.RequestBodySpec spec = client.post()
                        .uri(renderedUri)
                        .contentType(parsedContentType);
                renderedHeaders.forEach(spec::header);
                if (renderedBody != null) {
                    spec.body(renderedBody);
                }
                return spec.retrieve().body(String.class);
            });
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to invoke HTTP template SMS API",
                    ex);
        }

        verifyResponse(responseBody, successJsonPath, successExpectedValue);
    }

    private String renderUrl(String urlTemplate, Map<String, String> variables) {
        String working = urlTemplate.trim();
        String fragment = null;
        int hashIndex = working.indexOf('#');
        if (hashIndex >= 0) {
            fragment = working.substring(hashIndex + 1);
            working = working.substring(0, hashIndex);
        }
        String query = null;
        int queryIndex = working.indexOf('?');
        if (queryIndex >= 0) {
            query = working.substring(queryIndex + 1);
            working = working.substring(0, queryIndex);
        }
        StringBuilder sb = new StringBuilder(renderWithEscaper(working, variables, SmsCryptoSupport::rfc3986PercentEncode));
        if (query != null) {
            sb.append('?').append(renderWithEscaper(query, variables, HttpTemplateSmsSender::urlEncodeForm));
        }
        if (fragment != null) {
            sb.append('#').append(renderWithEscaper(fragment, variables, SmsCryptoSupport::rfc3986PercentEncode));
        }
        return sb.toString();
    }

    private String renderHeaderValue(String template, Map<String, String> variables) {
        return renderWithEscaper(template, variables, val -> val.replace("\r", "").replace("\n", ""));
    }

    private String renderBody(String bodyTemplate, String contentType, Map<String, String> variables) {
        String lowerContentType = contentType.toLowerCase(Locale.ROOT);
        if (lowerContentType.contains("json")) {
            return renderWithEscaper(bodyTemplate, variables, this::escapeJsonStringContent);
        }
        if (lowerContentType.contains("x-www-form-urlencoded")) {
            return renderWithEscaper(bodyTemplate, variables, HttpTemplateSmsSender::urlEncodeForm);
        }
        return renderWithEscaper(bodyTemplate, variables, val -> val);
    }

    private String renderWithEscaper(
            String template,
            Map<String, String> variables,
            java.util.function.UnaryOperator<String> escaper) {
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String rawValue = variables.getOrDefault(key, "");
            String escaped = escaper.apply(rawValue);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(escaped));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String escapeJsonStringContent(String value) {
        try {
            String quoted = objectMapper.writeValueAsString(value);
            return quoted.substring(1, quoted.length() - 1);
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to escape JSON value for HTTP SMS body",
                    ex);
        }
    }

    private static String urlEncodeForm(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void verifyResponse(String responseBody, String successJsonPath, String successExpectedValue) {
        if (!StringUtils.hasText(successJsonPath)) {
            return;
        }
        if (successExpectedValue == null) {
            throw new MultiAuthException(
                    AuthErrorCode.BAD_REQUEST,
                    "HTTP SMS successExpectedValue must be configured when successJsonPath is set");
        }
        if (!StringUtils.hasText(responseBody)) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "HTTP SMS API returned an empty response");
        }
        try {
            JsonNode current = objectMapper.readTree(responseBody);
            if (current == null) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "HTTP SMS API returned null JSON");
            }
            for (String segment : successJsonPath.trim().split("\\.")) {
                if (current == null || current.isMissingNode() || current.isNull()) {
                    break;
                }
                current = current.path(segment);
            }
            if (current == null || current.isMissingNode() || current.isNull()) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "HTTP SMS API response missing path [" + successJsonPath + "]");
            }
            String actual = current.asText();
            if (!successExpectedValue.equals(actual)) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "HTTP SMS API returned unexpected status at [" + successJsonPath + "]: " + actual);
            }
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to parse HTTP SMS API response",
                    ex);
        }
    }

    private static URI parseRenderedUri(String rawUri) {
        try {
            URI uri = URI.create(rawUri);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || !StringUtils.hasText(uri.getHost())) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid HTTP SMS target URL");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid HTTP SMS target URL", ex);
        }
    }

    private static MediaType parseMediaType(String contentType) {
        try {
            return MediaType.parseMediaType(contentType);
        } catch (IllegalArgumentException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid HTTP SMS contentType: " + contentType, ex);
        }
    }

    private static String firstNonBlank(String primary, String secondary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary.trim();
        }
        if (StringUtils.hasText(secondary)) {
            return secondary.trim();
        }
        return fallback;
    }

    private static String firstNonBlankRaw(String primary, String secondary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary;
        }
        if (StringUtils.hasText(secondary)) {
            return secondary;
        }
        return fallback;
    }

    private static String nonNullOrEmpty(String value) {
        return value != null ? value : "";
    }
}

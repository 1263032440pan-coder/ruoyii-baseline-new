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
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Native pure-JDK 17 China Mobile Cloud MAS ({@code cmcc-mas}) SMS sender supporting both
 * {@code tmpsubmit} (TEMPLATE) and {@code norsubmit} (NORMAL) HTTP JSON APIs.
 */
public class CmccMasSmsSender implements SmsSenderStrategy {

    public static final String PROVIDER = "cmcc-mas";

    private static final String DEFAULT_ENDPOINT = "https://112.35.1.155:1992/sms/tmpsubmit";
    private static final String DEFAULT_CONTENT_TEMPLATE = "您的登录验证码是：{code}，{ttlMinutes} 分钟内有效。";
    private static final MediaType TEXT_PLAIN_UTF8 = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

    private final MultiAuthHttpExecutor httpExecutor;
    private final MultiAuthProperties properties;
    private final ObjectMapper objectMapper;

    public CmccMasSmsSender(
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

        MultiAuthProperties.CmccMasSmsProperties globalCfg = smsProps.getCmccMas();
        MultiAuthProperties.CmccMasSmsProperties appCfg = appProps != null ? appProps.getCmccMas() : null;

        String endpoint = firstNonBlank(
                appCfg != null ? appCfg.getEndpoint() : null,
                globalCfg != null ? globalCfg.getEndpoint() : null,
                DEFAULT_ENDPOINT);
        String ecName = firstNonBlank(
                appCfg != null ? appCfg.getEcName() : null,
                globalCfg != null ? globalCfg.getEcName() : null,
                null);
        String apId = firstNonBlank(
                appCfg != null ? appCfg.getApId() : null,
                globalCfg != null ? globalCfg.getApId() : null,
                null);
        String secretKey = firstNonBlank(
                appCfg != null ? appCfg.getSecretKey() : null,
                globalCfg != null ? globalCfg.getSecretKey() : null,
                null);
        String sign = firstNonBlank(
                appCfg != null ? appCfg.getSign() : null,
                globalCfg != null ? globalCfg.getSign() : null,
                null);
        String templateId = firstNonBlank(
                appCfg != null ? appCfg.getTemplateId() : null,
                globalCfg != null ? globalCfg.getTemplateId() : null,
                null);
        String rawContentTemplate = firstNonBlank(
                appCfg != null ? appCfg.getContentTemplate() : null,
                globalCfg != null ? globalCfg.getContentTemplate() : null,
                null);
        String addSerial = nonNullOrEmpty(
                appCfg != null && appCfg.getAddSerial() != null ? appCfg.getAddSerial()
                        : (globalCfg != null ? globalCfg.getAddSerial() : null));

        MultiAuthProperties.CmccMasMode mode = resolveMode(appCfg, globalCfg, templateId, rawContentTemplate, endpoint);

        requireText(endpoint, "CMCC MAS endpoint is not configured");
        requireText(ecName, "CMCC MAS ecName is not configured");
        requireText(apId, "CMCC MAS apId is not configured");
        requireText(secretKey, "CMCC MAS secretKey is not configured");
        requireText(sign, "CMCC MAS sign is not configured");
        if (mode == MultiAuthProperties.CmccMasMode.TEMPLATE) {
            requireText(templateId, "CMCC MAS templateId is not configured for TEMPLATE mode");
        }

        String encodedPayload = buildEncodedPayload(
                mode, ecName, apId, secretKey, sign, templateId, rawContentTemplate, addSerial, phone, code, scene);
        URI targetUri = parseUri(endpoint);

        String responseBody;
        try {
            responseBody = httpExecutor.execute("sms", client -> client.post()
                    .uri(targetUri)
                    .contentType(TEXT_PLAIN_UTF8)
                    .body(encodedPayload)
                    .retrieve()
                    .body(String.class));
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (RestClientException ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to invoke CMCC MAS SMS API",
                    ex);
        }

        verifyResponse(responseBody);
    }

    private String buildEncodedPayload(
            MultiAuthProperties.CmccMasMode mode,
            String ecName,
            String apId,
            String secretKey,
            String sign,
            String templateId,
            String rawContentTemplate,
            String addSerial,
            String phone,
            String code,
            String scene) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("ecName", ecName);
            payload.put("apId", apId);
            if (mode == MultiAuthProperties.CmccMasMode.TEMPLATE) {
                String paramsJson = objectMapper.writeValueAsString(List.of(code));
                String mac = SmsCryptoSupport.md5Hex(
                        ecName + apId + secretKey + templateId + phone + paramsJson + sign + addSerial);
                payload.put("templateId", templateId);
                payload.put("mobiles", phone);
                payload.put("params", paramsJson);
                payload.put("sign", sign);
                payload.put("addSerial", addSerial);
                payload.put("mac", mac);
            } else {
                String template = StringUtils.hasText(rawContentTemplate)
                        ? rawContentTemplate
                        : DEFAULT_CONTENT_TEMPLATE;
                long ttlMinutes = Math.max(1L, (properties.getSecurity().getCodeTtlSeconds() + 59L) / 60L);
                String content = template
                        .replace("{code}", code)
                        .replace("{ttlMinutes}", String.valueOf(ttlMinutes))
                        .replace("{scene}", scene != null ? scene : "");
                String mac = SmsCryptoSupport.md5Hex(
                        ecName + apId + secretKey + phone + content + sign + addSerial);
                payload.put("mobiles", phone);
                payload.put("content", content);
                payload.put("sign", sign);
                payload.put("addSerial", addSerial);
                payload.put("mac", mac);
            }
            String json = objectMapper.writeValueAsString(payload);
            return SmsCryptoSupport.base64EncodeUtf8(json);
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to build CMCC MAS SMS payload",
                    ex);
        }
    }

    private void verifyResponse(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "CMCC MAS SMS API returned an empty response");
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            if (node == null) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "CMCC MAS SMS API returned null JSON");
            }
            boolean success = node.path("success").isBoolean() && node.path("success").asBoolean();
            String rspcod = node.path("rspcod").asText("");
            if (!success || !"success".equalsIgnoreCase(rspcod)) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "CMCC MAS SMS API returned failure: rspcod=" + rspcod);
            }
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to parse CMCC MAS SMS API response",
                    ex);
        }
    }

    private static MultiAuthProperties.CmccMasMode resolveMode(
            MultiAuthProperties.CmccMasSmsProperties appCfg,
            MultiAuthProperties.CmccMasSmsProperties globalCfg,
            String templateId,
            String rawContentTemplate,
            String endpoint) {
        if (appCfg != null && appCfg.getMode() != null) {
            return appCfg.getMode();
        }
        if (globalCfg != null && globalCfg.getMode() != null) {
            return globalCfg.getMode();
        }
        if (!StringUtils.hasText(templateId)
                && (StringUtils.hasText(rawContentTemplate)
                || (StringUtils.hasText(endpoint) && endpoint.endsWith("/norsubmit")))) {
            return MultiAuthProperties.CmccMasMode.NORMAL;
        }
        return MultiAuthProperties.CmccMasMode.TEMPLATE;
    }

    private static URI parseUri(String rawUri) {
        try {
            URI uri = URI.create(rawUri.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || !StringUtils.hasText(uri.getHost())) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid CMCC MAS endpoint URL");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid CMCC MAS endpoint URL", ex);
        }
    }

    private static void requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, message);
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

    private static String nonNullOrEmpty(String value) {
        return value != null ? value : "";
    }
}

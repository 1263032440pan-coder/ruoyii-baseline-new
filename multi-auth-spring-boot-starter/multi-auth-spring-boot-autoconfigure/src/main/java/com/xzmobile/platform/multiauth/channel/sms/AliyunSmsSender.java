package com.xzmobile.platform.multiauth.channel.sms;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Native pure-JDK 17 Aliyun Dysmsapi ({@code aliyun}) {@code SendSms} sender using
 * official {@code ACS3-HMAC-SHA256} (V3) request signing.
 */
public class AliyunSmsSender implements SmsSenderStrategy {

    public static final String PROVIDER = "aliyun";

    private static final String DEFAULT_ENDPOINT = "https://dysmsapi.aliyuncs.com";
    private static final String DEFAULT_CODE_PARAM_NAME = "code";
    private static final String ACTION = "SendSms";
    private static final String VERSION = "2017-05-25";
    private static final String ALGORITHM = "ACS3-HMAC-SHA256";
    private static final DateTimeFormatter ACS_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    private final MultiAuthHttpExecutor httpExecutor;
    private final MultiAuthProperties properties;
    private final Clock clock;
    private final Supplier<String> nonceGenerator;
    private final ObjectMapper objectMapper;

    public AliyunSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties) {
        this(httpExecutor, properties, Clock.systemUTC(), () -> UUID.randomUUID().toString());
    }

    public AliyunSmsSender(
            MultiAuthHttpExecutor httpExecutor,
            MultiAuthProperties properties,
            Clock clock,
            Supplier<String> nonceGenerator) {
        this.httpExecutor = Objects.requireNonNull(httpExecutor, "httpExecutor must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.nonceGenerator = Objects.requireNonNull(nonceGenerator, "nonceGenerator must not be null");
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

        MultiAuthProperties.AliyunSmsProperties globalCfg = smsProps.getAliyun();
        MultiAuthProperties.AliyunSmsProperties appCfg = appProps != null ? appProps.getAliyun() : null;

        String endpoint = firstNonBlank(
                appCfg != null ? appCfg.getEndpoint() : null,
                globalCfg != null ? globalCfg.getEndpoint() : null,
                DEFAULT_ENDPOINT);
        String accessKeyId = firstNonBlank(
                appCfg != null ? appCfg.getAccessKeyId() : null,
                globalCfg != null ? globalCfg.getAccessKeyId() : null,
                null);
        String accessKeySecret = firstNonBlank(
                appCfg != null ? appCfg.getAccessKeySecret() : null,
                globalCfg != null ? globalCfg.getAccessKeySecret() : null,
                null);
        String signName = firstNonBlank(
                appCfg != null ? appCfg.getSignName() : null,
                globalCfg != null ? globalCfg.getSignName() : null,
                appProps != null ? appProps.getSignName() : null,
                smsProps.getSignName(),
                null);
        String templateCode = firstNonBlank(
                appCfg != null ? appCfg.getTemplateCode() : null,
                globalCfg != null ? globalCfg.getTemplateCode() : null,
                appProps != null ? appProps.getTemplateCode() : null,
                smsProps.getTemplateCode(),
                null);
        String codeParamName = firstNonBlank(
                appCfg != null ? appCfg.getCodeParamName() : null,
                globalCfg != null ? globalCfg.getCodeParamName() : null,
                DEFAULT_CODE_PARAM_NAME);
        String ttlParamName = firstNonBlank(
                appCfg != null ? appCfg.getTtlParamName() : null,
                globalCfg != null ? globalCfg.getTtlParamName() : null,
                null);

        requireText(endpoint, "Aliyun SMS endpoint is not configured");
        requireText(accessKeyId, "Aliyun SMS accessKeyId is not configured");
        requireText(accessKeySecret, "Aliyun SMS accessKeySecret is not configured");
        requireText(signName, "Aliyun SMS signName is not configured");
        requireText(templateCode, "Aliyun SMS templateCode is not configured");

        URI endpointUri = parseEndpointUri(endpoint);
        String canonicalUri = StringUtils.hasText(endpointUri.getRawPath()) ? endpointUri.getRawPath() : "/";
        String hostHeader = endpointUri.getPort() > 0
                ? endpointUri.getHost() + ":" + endpointUri.getPort()
                : endpointUri.getHost();

        String templateParamJson = buildTemplateParamJson(codeParamName, ttlParamName, code);

        TreeMap<String, String> queryParams = new TreeMap<>();
        queryParams.put("PhoneNumbers", phone);
        queryParams.put("SignName", signName);
        queryParams.put("TemplateCode", templateCode);
        queryParams.put("TemplateParam", templateParamJson);

        String canonicalQueryString = queryParams.entrySet().stream()
                .map(entry -> SmsCryptoSupport.rfc3986PercentEncode(entry.getKey())
                        + "="
                        + SmsCryptoSupport.rfc3986PercentEncode(entry.getValue()))
                .collect(Collectors.joining("&"));

        URI requestUri = URI.create(endpointUri.getScheme() + "://" + hostHeader + canonicalUri + "?" + canonicalQueryString);

        String acsDate = ACS_DATE_FORMATTER.format(Instant.now(clock));
        String nonce = nonceGenerator.get();
        String contentSha256 = SmsCryptoSupport.EMPTY_SHA256_HEX;

        TreeMap<String, String> signedHeaderMap = new TreeMap<>();
        signedHeaderMap.put("host", hostHeader);
        signedHeaderMap.put("x-acs-action", ACTION);
        signedHeaderMap.put("x-acs-content-sha256", contentSha256);
        signedHeaderMap.put("x-acs-date", acsDate);
        signedHeaderMap.put("x-acs-signature-nonce", nonce);
        signedHeaderMap.put("x-acs-version", VERSION);

        StringBuilder canonicalHeaders = new StringBuilder();
        for (Map.Entry<String, String> entry : signedHeaderMap.entrySet()) {
            canonicalHeaders.append(entry.getKey()).append(':').append(entry.getValue().trim()).append('\n');
        }
        String signedHeaders = String.join(";", signedHeaderMap.keySet());

        String canonicalRequest = "POST\n"
                + canonicalUri + "\n"
                + canonicalQueryString + "\n"
                + canonicalHeaders + "\n"
                + signedHeaders + "\n"
                + contentSha256;

        String stringToSign = ALGORITHM + "\n" + SmsCryptoSupport.sha256Hex(canonicalRequest);
        String signature = SmsCryptoSupport.hmacSha256Hex(accessKeySecret, stringToSign);
        String authorization = ALGORITHM
                + " Credential=" + accessKeyId
                + ",SignedHeaders=" + signedHeaders
                + ",Signature=" + signature;

        String responseBody;
        try {
            responseBody = httpExecutor.execute("sms", client -> client.post()
                    .uri(requestUri)
                    .header("host", hostHeader)
                    .header("x-acs-action", ACTION)
                    .header("x-acs-version", VERSION)
                    .header("x-acs-date", acsDate)
                    .header("x-acs-signature-nonce", nonce)
                    .header("x-acs-content-sha256", contentSha256)
                    .header("Authorization", authorization)
                    .retrieve()
                    .body(String.class));
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            throw buildHttpError(ex);
        } catch (RestClientException ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to invoke Aliyun SMS API",
                    ex);
        }

        verifyResponse(responseBody);
    }

    private String buildTemplateParamJson(String codeParamName, String ttlParamName, String code) {
        try {
            Map<String, String> params = new LinkedHashMap<>();
            params.put(codeParamName, code);
            if (StringUtils.hasText(ttlParamName)) {
                long ttlMinutes = Math.max(1L, (properties.getSecurity().getCodeTtlSeconds() + 59L) / 60L);
                params.put(ttlParamName, String.valueOf(ttlMinutes));
            }
            return objectMapper.writeValueAsString(params);
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to serialize Aliyun SMS TemplateParam",
                    ex);
        }
    }

    private MultiAuthException buildHttpError(RestClientResponseException ex) {
        String detail = "";
        String body = ex.getResponseBodyAsString();
        if (StringUtils.hasText(body)) {
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node != null) {
                    String errCode = node.path("Code").asText("");
                    String errMsg = node.path("Message").asText("");
                    if (StringUtils.hasText(errCode)) {
                        detail = ": Code=" + errCode + (StringUtils.hasText(errMsg) ? ", Message=" + errMsg : "");
                    }
                }
            } catch (Exception ignored) {
                // Keep generic message when error body is not JSON
            }
        }
        return new MultiAuthException(
                AuthErrorCode.THIRD_PARTY_API_ERROR,
                "Aliyun SMS API HTTP error [" + ex.getStatusCode().value() + "]" + detail,
                ex);
    }

    private void verifyResponse(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Aliyun SMS API returned an empty response");
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            if (node == null) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "Aliyun SMS API returned null JSON");
            }
            String respCode = node.path("Code").asText("");
            if (!"OK".equals(respCode)) {
                String message = node.path("Message").asText("");
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "Aliyun SMS API error: Code=" + respCode
                                + (StringUtils.hasText(message) ? ", Message=" + message : ""));
            }
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to parse Aliyun SMS API response",
                    ex);
        }
    }

    private static URI parseEndpointUri(String rawEndpoint) {
        try {
            URI uri = URI.create(rawEndpoint.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || !StringUtils.hasText(uri.getHost())) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid Aliyun SMS endpoint URL");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid Aliyun SMS endpoint URL", ex);
        }
    }

    private static void requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, message);
        }
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (StringUtils.hasText(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }
}

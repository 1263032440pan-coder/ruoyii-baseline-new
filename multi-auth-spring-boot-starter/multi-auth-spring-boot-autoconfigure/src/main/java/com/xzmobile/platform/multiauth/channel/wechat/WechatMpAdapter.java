package com.xzmobile.platform.multiauth.channel.wechat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AbstractOAuthChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.http.MultiAuthHttpExecutor;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.OAuthStatePayload;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * WeChat Official Account / Test Account OAuth2 web authorization adapter.
 */
public class WechatMpAdapter extends AbstractOAuthChannelAdapter {

    public static final String CHANNEL = "wechat-mp";

    private static final String DEFAULT_SCOPE = "snsapi_userinfo";
    private static final String AUTHORIZE_ENDPOINT = "https://open.weixin.qq.com/connect/oauth2/authorize";
    private static final String ACCESS_TOKEN_ENDPOINT = "https://api.weixin.qq.com/sns/oauth2/access_token";
    private static final String USER_INFO_ENDPOINT = "https://api.weixin.qq.com/sns/userinfo";

    private final MultiAuthHttpExecutor httpExecutor;
    private final ObjectMapper objectMapper;

    public WechatMpAdapter(
            AuthStateStore stateStore,
            MultiAuthProperties properties,
            MultiAuthHttpExecutor httpExecutor) {
        super(stateStore, properties);
        this.httpExecutor = Objects.requireNonNull(httpExecutor, "httpExecutor must not be null");
        this.objectMapper = new ObjectMapper();
        this.objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    @Override
    public String channel() {
        return CHANNEL;
    }

    @Override
    public boolean supportsAppKey(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.WechatMpChannelProperties> map = properties.getChannels().getWechatMp();
        return map != null && map.containsKey(resolved);
    }

    @Override
    public boolean isEnabled(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.WechatMpChannelProperties> map = properties.getChannels().getWechatMp();
        if (map == null) {
            return false;
        }
        MultiAuthProperties.WechatMpChannelProperties cfg = map.get(resolved);
        return cfg != null && cfg.isEnabled();
    }

    @Override
    protected String doBuildAuthorizeUrl(
            String appKey,
            String state,
            OAuthAuthorizeRequest request,
            AuthContext context) {
        MultiAuthProperties.WechatMpChannelProperties cfg = requireConfig(appKey);
        if (!StringUtils.hasText(cfg.getAppId())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "WeChat MP appId is not configured");
        }
        String redirectUri = resolveRedirectUri(cfg, request.getRedirectUri());
        String scope = resolveScope(cfg, request.getScope());
        return AUTHORIZE_ENDPOINT
                + "?appid=" + urlEncode(cfg.getAppId().trim())
                + "&redirect_uri=" + urlEncode(redirectUri)
                + "&response_type=code"
                + "&scope=" + urlEncode(scope)
                + "&state=" + urlEncode(state)
                + "#wechat_redirect";
    }

    @Override
    protected AuthIdentity exchangeIdentity(
            AuthLoginRequest request,
            OAuthStatePayload statePayload,
            AuthContext context) {
        String appKey = StringUtils.hasText(statePayload.getAppKey())
                ? statePayload.getAppKey()
                : request.resolvedAppKey();
        MultiAuthProperties.WechatMpChannelProperties cfg = requireConfig(appKey);
        if (!StringUtils.hasText(cfg.getAppId()) || !StringUtils.hasText(cfg.getAppSecret())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "WeChat MP appId or appSecret is not configured");
        }
        if (!StringUtils.hasText(request.getCredential())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "WeChat OAuth authorization code is required");
        }

        String tokenUrl = ACCESS_TOKEN_ENDPOINT
                + "?appid=" + urlEncode(cfg.getAppId().trim())
                + "&secret=" + urlEncode(cfg.getAppSecret().trim())
                + "&code=" + urlEncode(request.getCredential().trim())
                + "&grant_type=authorization_code";

        String tokenBody = httpExecutor.getForString(CHANNEL, tokenUrl);
        JsonNode tokenNode = parseWechatJson(tokenBody, "access_token");

        String openId = textOrNull(tokenNode, "openid");
        if (!StringUtils.hasText(openId)) {
            throw new MultiAuthException(AuthErrorCode.THIRD_PARTY_API_ERROR, "WeChat response missing openid");
        }
        String unionId = textOrNull(tokenNode, "unionid");
        String accessToken = textOrNull(tokenNode, "access_token");
        String responseScope = textOrNull(tokenNode, "scope");

        String effectiveScope = resolveScope(cfg, statePayload.getScope());
        String nickname = null;
        String avatar = null;
        Map<String, Object> rawAttributes = new LinkedHashMap<>();
        if (StringUtils.hasText(responseScope)) {
            rawAttributes.put("scope", responseScope);
        }

        boolean shouldFetchUserInfo = DEFAULT_SCOPE.equalsIgnoreCase(effectiveScope)
                || (StringUtils.hasText(responseScope) && responseScope.contains(DEFAULT_SCOPE));
        if (shouldFetchUserInfo && StringUtils.hasText(accessToken)) {
            String userInfoUrl = USER_INFO_ENDPOINT
                    + "?access_token=" + urlEncode(accessToken)
                    + "&openid=" + urlEncode(openId)
                    + "&lang=zh_CN";
            String userInfoBody = httpExecutor.getForString(CHANNEL, userInfoUrl);
            JsonNode userNode = parseWechatJson(userInfoBody, "userinfo");
            nickname = textOrNull(userNode, "nickname");
            avatar = textOrNull(userNode, "headimgurl");
            if (!StringUtils.hasText(unionId)) {
                unionId = textOrNull(userNode, "unionid");
            }
            copyNonEmptyAttribute(userNode, "sex", rawAttributes);
            copyNonEmptyAttribute(userNode, "province", rawAttributes);
            copyNonEmptyAttribute(userNode, "city", rawAttributes);
            copyNonEmptyAttribute(userNode, "country", rawAttributes);
        }

        return AuthIdentity.builder()
                .channel(CHANNEL)
                .appKey(appKey)
                .principalId(openId)
                .openId(openId)
                .unionId(unionId)
                .nickname(nickname)
                .avatar(avatar)
                .rawAttributes(rawAttributes)
                .build();
    }

    private MultiAuthProperties.WechatMpChannelProperties requireConfig(String appKey) {
        Map<String, MultiAuthProperties.WechatMpChannelProperties> map = properties.getChannels().getWechatMp();
        MultiAuthProperties.WechatMpChannelProperties cfg = map != null ? map.get(appKey) : null;
        if (cfg == null) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "No wechat-mp configuration found for appKey [" + appKey + "]");
        }
        return cfg;
    }

    private String resolveRedirectUri(MultiAuthProperties.WechatMpChannelProperties cfg, String requestedRedirectUri) {
        if (!StringUtils.hasText(requestedRedirectUri)) {
            if (!StringUtils.hasText(cfg.getRedirectUri())) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "WeChat MP redirectUri is not configured");
            }
            return cfg.getRedirectUri().trim();
        }
        String candidate = requestedRedirectUri.trim();
        URI candidateUri = parseHttpUri(candidate);
        String candidateHost = candidateUri.getHost();
        List<String> allowedHosts = cfg.getAllowedRedirectHosts();
        boolean hasConfiguredHosts = allowedHosts != null && !allowedHosts.isEmpty();
        if (hasConfiguredHosts) {
            boolean matched = allowedHosts.stream()
                    .filter(StringUtils::hasText)
                    .anyMatch(h -> h.trim().equalsIgnoreCase(candidateHost));
            if (!matched) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Redirect URI host is not in allowed list");
            }
            return candidate;
        }
        if (StringUtils.hasText(cfg.getRedirectUri())) {
            URI defaultUri = parseHttpUri(cfg.getRedirectUri().trim());
            if (defaultUri.getHost() != null && !defaultUri.getHost().equalsIgnoreCase(candidateHost)) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Redirect URI host mismatch");
            }
        }
        return candidate;
    }

    private static URI parseHttpUri(String rawUri) {
        try {
            URI uri = URI.create(rawUri);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || !StringUtils.hasText(uri.getHost())) {
                throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid redirect URI");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid redirect URI", ex);
        }
    }

    private static String resolveScope(MultiAuthProperties.WechatMpChannelProperties cfg, String requestedScope) {
        if (StringUtils.hasText(requestedScope)) {
            return requestedScope.trim();
        }
        if (StringUtils.hasText(cfg.getScope())) {
            return cfg.getScope().trim();
        }
        return DEFAULT_SCOPE;
    }

    private JsonNode parseWechatJson(String body, String operation) {
        if (!StringUtils.hasText(body)) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "WeChat " + operation + " returned an empty response");
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node != null && node.hasNonNull("errcode")) {
                int errcode = node.get("errcode").asInt(0);
                if (errcode != 0) {
                    String errmsg = textOrNull(node, "errmsg");
                    throw new MultiAuthException(
                            AuthErrorCode.THIRD_PARTY_API_ERROR,
                            "WeChat " + operation + " error [" + errcode + "]: " + errmsg);
                }
            }
            if (node == null) {
                throw new MultiAuthException(
                        AuthErrorCode.THIRD_PARTY_API_ERROR,
                        "WeChat " + operation + " returned null JSON");
            }
            return node;
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Failed to parse WeChat " + operation + " response",
                    ex);
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String val = node.get(field).asText();
        return StringUtils.hasText(val) ? val : null;
    }

    private static void copyNonEmptyAttribute(JsonNode node, String field, Map<String, Object> target) {
        if (node.hasNonNull(field)) {
            JsonNode child = node.get(field);
            if (child.isNumber()) {
                target.put(field, child.numberValue());
            } else {
                String text = child.asText();
                if (StringUtils.hasText(text)) {
                    target.put(field, text);
                }
            }
        }
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

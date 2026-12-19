package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request to build a third-party OAuth2 authorization redirect URL.
 */
public class OAuthAuthorizeRequest {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String redirectUri;
    private String scope;
    private Map<String, String> extras = new LinkedHashMap<>();

    public OAuthAuthorizeRequest() {
    }

    public String resolvedAppKey() {
        return StringUtils.hasText(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getAppKey() {
        return appKey;
    }

    public void setAppKey(String appKey) {
        this.appKey = appKey;
    }

    public String getRedirectUri() {
        return redirectUri;
    }

    public void setRedirectUri(String redirectUri) {
        this.redirectUri = redirectUri;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public Map<String, String> getExtras() {
        return extras;
    }

    public void setExtras(Map<String, String> extras) {
        this.extras = extras == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extras);
    }
}

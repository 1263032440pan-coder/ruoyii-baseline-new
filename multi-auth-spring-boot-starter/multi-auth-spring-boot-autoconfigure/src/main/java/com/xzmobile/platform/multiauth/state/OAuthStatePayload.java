package com.xzmobile.platform.multiauth.state;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Payload persisted alongside a one-time OAuth2 CSRF state token.
 */
public class OAuthStatePayload {

    private String channel;
    private String appKey;
    private String redirectUri;
    private String scope;
    private Map<String, String> extras = new LinkedHashMap<>();

    public OAuthStatePayload() {
    }

    public OAuthStatePayload(String channel, String appKey, String redirectUri, String scope, Map<String, String> extras) {
        this.channel = channel;
        this.appKey = appKey;
        this.redirectUri = redirectUri;
        this.scope = scope;
        this.extras = extras == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extras);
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

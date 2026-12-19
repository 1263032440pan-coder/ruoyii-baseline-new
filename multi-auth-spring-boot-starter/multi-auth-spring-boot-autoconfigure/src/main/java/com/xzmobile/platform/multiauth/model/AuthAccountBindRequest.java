package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request payload for binding an additional login channel (or setting an initial password)
 * on an already-authenticated user account.
 */
public class AuthAccountBindRequest {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String principal;
    private String credential;
    private String oauthCode;
    private String state;
    private Map<String, Object> extras = new LinkedHashMap<>();

    public AuthAccountBindRequest() {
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

    public String getPrincipal() {
        return principal;
    }

    public void setPrincipal(String principal) {
        this.principal = principal;
    }

    public String getCredential() {
        return credential;
    }

    public void setCredential(String credential) {
        this.credential = credential;
    }

    public String getOauthCode() {
        return oauthCode;
    }

    public void setOauthCode(String oauthCode) {
        this.oauthCode = oauthCode;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Map<String, Object> getExtras() {
        return extras;
    }

    public void setExtras(Map<String, Object> extras) {
        this.extras = extras == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extras);
    }
}

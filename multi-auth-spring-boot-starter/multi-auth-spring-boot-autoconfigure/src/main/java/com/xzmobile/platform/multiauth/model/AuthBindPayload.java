package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Payload for binding a pending third-party/new-channel identity to an existing host account.
 */
public class AuthBindPayload {

    private String pendingToken;
    private String bindChannel;
    private String bindAppKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String principal;
    private String credential;
    private Map<String, Object> extras = new LinkedHashMap<>();

    public AuthBindPayload() {
    }

    public String resolvedBindAppKey() {
        return StringUtils.hasText(bindAppKey) ? bindAppKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    public String getPendingToken() {
        return pendingToken;
    }

    public void setPendingToken(String pendingToken) {
        this.pendingToken = pendingToken;
    }

    public String getBindChannel() {
        return bindChannel;
    }

    public void setBindChannel(String bindChannel) {
        this.bindChannel = bindChannel;
    }

    public String getBindAppKey() {
        return bindAppKey;
    }

    public void setBindAppKey(String bindAppKey) {
        this.bindAppKey = bindAppKey;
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

    public Map<String, Object> getExtras() {
        return extras;
    }

    public void setExtras(Map<String, Object> extras) {
        this.extras = extras == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extras);
    }
}

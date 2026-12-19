package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Payload for explicit registration or profile-completion registration via pendingToken.
 */
public class AuthRegisterPayload {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String pendingToken;
    private String principal;
    private String credential;
    private String nickname;
    private String avatar;
    private Map<String, Object> profile = new LinkedHashMap<>();

    public AuthRegisterPayload() {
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

    public String getPendingToken() {
        return pendingToken;
    }

    public void setPendingToken(String pendingToken) {
        this.pendingToken = pendingToken;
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

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getAvatar() {
        return avatar;
    }

    public void setAvatar(String avatar) {
        this.avatar = avatar;
    }

    public Map<String, Object> getProfile() {
        return profile;
    }

    public void setProfile(Map<String, Object> profile) {
        this.profile = profile == null ? new LinkedHashMap<>() : new LinkedHashMap<>(profile);
    }
}

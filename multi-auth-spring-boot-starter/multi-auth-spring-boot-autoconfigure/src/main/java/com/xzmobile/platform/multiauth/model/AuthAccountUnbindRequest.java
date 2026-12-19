package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

/**
 * Request payload for unbinding an authentication channel from an already-authenticated user account.
 */
public class AuthAccountUnbindRequest {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;

    public AuthAccountUnbindRequest() {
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
}

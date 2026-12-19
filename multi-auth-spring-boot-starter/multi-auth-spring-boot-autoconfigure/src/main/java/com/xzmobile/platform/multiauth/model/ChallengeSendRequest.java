package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

/**
 * Request to send an asynchronous challenge code (e.g. SMS or email OTP).
 */
public class ChallengeSendRequest {

    public static final String DEFAULT_SCENE = "login";

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String target;
    private String scene = DEFAULT_SCENE;

    public ChallengeSendRequest() {
    }

    public String resolvedAppKey() {
        return StringUtils.hasText(appKey) ? appKey.trim() : AuthLoginRequest.DEFAULT_APP_KEY;
    }

    public String resolvedScene() {
        return StringUtils.hasText(scene) ? scene.trim() : DEFAULT_SCENE;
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

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public String getScene() {
        return scene;
    }

    public void setScene(String scene) {
        this.scene = scene;
    }
}

package com.xzmobile.platform.multiauth.model;

import org.springframework.util.StringUtils;

import java.time.Instant;

/**
 * View model representing a single authentication channel bound to an account.
 * Raw openId / phone / email is never exposed directly; {@code maskedPrincipal} is safe for UI display.
 */
public class AuthChannelBinding {

    private String channel;
    private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
    private String maskedPrincipal;
    private String nickname;
    private String avatar;
    private Instant boundAt;
    private boolean removable;

    public AuthChannelBinding() {
    }

    private AuthChannelBinding(Builder builder) {
        this.channel = builder.channel;
        this.appKey = StringUtils.hasText(builder.appKey)
                ? builder.appKey.trim()
                : AuthLoginRequest.DEFAULT_APP_KEY;
        this.maskedPrincipal = builder.maskedPrincipal;
        this.nickname = builder.nickname;
        this.avatar = builder.avatar;
        this.boundAt = builder.boundAt;
        this.removable = builder.removable;
    }

    public static Builder builder() {
        return new Builder();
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

    public String getMaskedPrincipal() {
        return maskedPrincipal;
    }

    public void setMaskedPrincipal(String maskedPrincipal) {
        this.maskedPrincipal = maskedPrincipal;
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

    public Instant getBoundAt() {
        return boundAt;
    }

    public void setBoundAt(Instant boundAt) {
        this.boundAt = boundAt;
    }

    public boolean isRemovable() {
        return removable;
    }

    public void setRemovable(boolean removable) {
        this.removable = removable;
    }

    public static final class Builder {

        private String channel;
        private String appKey = AuthLoginRequest.DEFAULT_APP_KEY;
        private String maskedPrincipal;
        private String nickname;
        private String avatar;
        private Instant boundAt;
        private boolean removable;

        private Builder() {
        }

        public Builder channel(String channel) {
            this.channel = channel;
            return this;
        }

        public Builder appKey(String appKey) {
            this.appKey = appKey;
            return this;
        }

        public Builder maskedPrincipal(String maskedPrincipal) {
            this.maskedPrincipal = maskedPrincipal;
            return this;
        }

        public Builder nickname(String nickname) {
            this.nickname = nickname;
            return this;
        }

        public Builder avatar(String avatar) {
            this.avatar = avatar;
            return this;
        }

        public Builder boundAt(Instant boundAt) {
            this.boundAt = boundAt;
            return this;
        }

        public Builder removable(boolean removable) {
            this.removable = removable;
            return this;
        }

        public AuthChannelBinding build() {
            return new AuthChannelBinding(this);
        }
    }
}

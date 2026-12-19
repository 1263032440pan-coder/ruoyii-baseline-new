package com.xzmobile.platform.multiauth.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Standardized identity produced by any authentication channel adapter.
 */
public class AuthIdentity {

    private String channel;
    private String appKey;
    private String principalId;
    private String openId;
    private String unionId;
    private String phone;
    private String email;
    private String username;
    private String nickname;
    private String avatar;
    private Map<String, Object> rawAttributes = new LinkedHashMap<>();

    public AuthIdentity() {
    }

    private AuthIdentity(Builder builder) {
        this.channel = builder.channel;
        this.appKey = builder.appKey;
        this.principalId = builder.principalId;
        this.openId = builder.openId;
        this.unionId = builder.unionId;
        this.phone = builder.phone;
        this.email = builder.email;
        this.username = builder.username;
        this.nickname = builder.nickname;
        this.avatar = builder.avatar;
        this.rawAttributes = builder.rawAttributes == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(builder.rawAttributes);
    }

    public static Builder builder() {
        return new Builder();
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

    public String getPrincipalId() {
        return principalId;
    }

    public void setPrincipalId(String principalId) {
        this.principalId = principalId;
    }

    public String getOpenId() {
        return openId;
    }

    public void setOpenId(String openId) {
        this.openId = openId;
    }

    public String getUnionId() {
        return unionId;
    }

    public void setUnionId(String unionId) {
        this.unionId = unionId;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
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

    public Map<String, Object> getRawAttributes() {
        return rawAttributes;
    }

    public void setRawAttributes(Map<String, Object> rawAttributes) {
        this.rawAttributes = rawAttributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(rawAttributes);
    }

    public static final class Builder {

        private String channel;
        private String appKey;
        private String principalId;
        private String openId;
        private String unionId;
        private String phone;
        private String email;
        private String username;
        private String nickname;
        private String avatar;
        private Map<String, Object> rawAttributes = new LinkedHashMap<>();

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

        public Builder principalId(String principalId) {
            this.principalId = principalId;
            return this;
        }

        public Builder openId(String openId) {
            this.openId = openId;
            return this;
        }

        public Builder unionId(String unionId) {
            this.unionId = unionId;
            return this;
        }

        public Builder phone(String phone) {
            this.phone = phone;
            return this;
        }

        public Builder email(String email) {
            this.email = email;
            return this;
        }

        public Builder username(String username) {
            this.username = username;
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

        public Builder rawAttributes(Map<String, Object> rawAttributes) {
            this.rawAttributes = rawAttributes == null
                    ? new LinkedHashMap<>()
                    : new LinkedHashMap<>(rawAttributes);
            return this;
        }

        public Builder putRawAttribute(String key, Object value) {
            if (key != null) {
                this.rawAttributes.put(key, value);
            }
            return this;
        }

        public AuthIdentity build() {
            return new AuthIdentity(this);
        }
    }
}

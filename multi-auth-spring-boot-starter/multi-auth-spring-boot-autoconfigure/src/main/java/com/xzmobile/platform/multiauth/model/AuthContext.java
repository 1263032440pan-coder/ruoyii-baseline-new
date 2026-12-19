package com.xzmobile.platform.multiauth.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request-scoped authentication context carrying client metadata and per-request attributes.
 */
public class AuthContext {

    public static final String ATTR_AUTHENTICATED_USER = "multi_auth.authenticated_user";
    public static final String ATTR_DECRYPTED_CREDENTIAL = "multi_auth.decrypted_password";

    private String clientIp;
    private String userAgent;
    private String clientType;
    private Map<String, String> headers = new LinkedHashMap<>();
    private Map<String, Object> attributes = new LinkedHashMap<>();

    public AuthContext() {
    }

    private AuthContext(Builder builder) {
        this.clientIp = builder.clientIp;
        this.userAgent = builder.userAgent;
        this.clientType = builder.clientType;
        this.headers = builder.headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(builder.headers);
        this.attributes = builder.attributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(builder.attributes);
    }

    public static AuthContext empty() {
        return new AuthContext();
    }

    public static Builder builder() {
        return new Builder();
    }

    public void putAttribute(String key, Object value) {
        if (key != null) {
            if (this.attributes == null) {
                this.attributes = new LinkedHashMap<>();
            }
            this.attributes.put(key, value);
        }
    }

    @SuppressWarnings("unchecked")
    public <T> T getAttribute(String key, Class<T> type) {
        if (key == null || type == null || this.attributes == null) {
            return null;
        }
        Object value = this.attributes.get(key);
        if (type.isInstance(value)) {
            return (T) value;
        }
        return null;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getClientType() {
        return clientType;
    }

    public void setClientType(String clientType) {
        this.clientType = clientType;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public void setHeaders(Map<String, String> headers) {
        this.headers = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public void setAttributes(Map<String, Object> attributes) {
        this.attributes = attributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(attributes);
    }

    public static final class Builder {

        private String clientIp;
        private String userAgent;
        private String clientType;
        private Map<String, String> headers = new LinkedHashMap<>();
        private Map<String, Object> attributes = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder clientIp(String clientIp) {
            this.clientIp = clientIp;
            return this;
        }

        public Builder userAgent(String userAgent) {
            this.userAgent = userAgent;
            return this;
        }

        public Builder clientType(String clientType) {
            this.clientType = clientType;
            return this;
        }

        public Builder headers(Map<String, String> headers) {
            this.headers = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
            return this;
        }

        public Builder putHeader(String key, String value) {
            if (key != null) {
                this.headers.put(key, value);
            }
            return this;
        }

        public Builder attributes(Map<String, Object> attributes) {
            this.attributes = attributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(attributes);
            return this;
        }

        public Builder putAttribute(String key, Object value) {
            if (key != null) {
                this.attributes.put(key, value);
            }
            return this;
        }

        public AuthContext build() {
            return new AuthContext(this);
        }
    }
}

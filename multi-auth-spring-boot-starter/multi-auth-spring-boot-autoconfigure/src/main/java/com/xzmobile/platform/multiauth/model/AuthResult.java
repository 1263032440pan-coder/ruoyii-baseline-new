package com.xzmobile.platform.multiauth.model;

/**
 * Unified result returned from authentication, registration, or binding operations.
 *
 * @param <T> host-issued token type
 */
public class AuthResult<T> {

    private AuthResultStatus status;
    private T token;
    private String pendingToken;
    private Long pendingExpiresIn;
    private String channel;

    public AuthResult() {
    }

    public static <T> AuthResult<T> authenticated(String channel, T token) {
        AuthResult<T> result = new AuthResult<>();
        result.setStatus(AuthResultStatus.AUTHENTICATED);
        result.setChannel(channel);
        result.setToken(token);
        return result;
    }

    public static <T> AuthResult<T> needBindOrProfile(String channel, String pendingToken, long pendingExpiresIn) {
        AuthResult<T> result = new AuthResult<>();
        result.setStatus(AuthResultStatus.NEED_BIND_OR_PROFILE);
        result.setChannel(channel);
        result.setPendingToken(pendingToken);
        result.setPendingExpiresIn(pendingExpiresIn);
        return result;
    }

    public AuthResultStatus getStatus() {
        return status;
    }

    public void setStatus(AuthResultStatus status) {
        this.status = status;
    }

    public T getToken() {
        return token;
    }

    public void setToken(T token) {
        this.token = token;
    }

    public String getPendingToken() {
        return pendingToken;
    }

    public void setPendingToken(String pendingToken) {
        this.pendingToken = pendingToken;
    }

    public Long getPendingExpiresIn() {
        return pendingExpiresIn;
    }

    public void setPendingExpiresIn(Long pendingExpiresIn) {
        this.pendingExpiresIn = pendingExpiresIn;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }
}

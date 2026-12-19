package com.xzmobile.platform.multiauth.model;

/**
 * Response containing the generated OAuth2 authorization URL and one-time state token.
 */
public class OAuthAuthorizeUrlResponse {

    private String authorizeUrl;
    private String state;
    private long expiresIn;

    public OAuthAuthorizeUrlResponse() {
    }

    public OAuthAuthorizeUrlResponse(String authorizeUrl, String state, long expiresIn) {
        this.authorizeUrl = authorizeUrl;
        this.state = state;
        this.expiresIn = expiresIn;
    }

    public String getAuthorizeUrl() {
        return authorizeUrl;
    }

    public void setAuthorizeUrl(String authorizeUrl) {
        this.authorizeUrl = authorizeUrl;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(long expiresIn) {
        this.expiresIn = expiresIn;
    }
}

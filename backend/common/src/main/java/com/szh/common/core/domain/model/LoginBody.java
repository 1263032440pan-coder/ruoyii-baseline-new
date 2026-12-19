package com.szh.common.core.domain.model;

/**
 * 用户登录对象
 *
 * @author admin
 */
public class LoginBody {
    /**
     * 用户名
     */
    private String username;

    /**
     * 用户密码
     */
    private String password;

    /**
     * 验证码
     */
    private String code;

    /**
     * 唯一标识
     */
    private String uuid;

    /**
     * 密码是否 RSA 加密
     */
    private Boolean encrypted;

    /**
     * RSA 密钥 uuid（用于加密传输）
     */
    private String rsaUuid;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getUuid() {
        return uuid;
    }

    public void setUuid(String uuid) {
        this.uuid = uuid;
    }

    public Boolean getEncrypted() {
        return encrypted;
    }

    public void setEncrypted(Boolean encrypted) {
        this.encrypted = encrypted;
    }

    public String getRsaUuid() {
        return rsaUuid;
    }

    public void setRsaUuid(String rsaUuid) {
        this.rsaUuid = rsaUuid;
    }
}

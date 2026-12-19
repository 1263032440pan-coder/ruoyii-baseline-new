package com.szh.common.core.domain.vo;

/**
 * RSA 公钥信息 VO
 *
 * @author admin
 */
public class RsaPublicKeyVO {
    /**
     * 密钥唯一标识
     */
    private String uuid;

    /**
     * RSA 公钥（Base64 编码）
     */
    private String publicKey;

    /**
     * 是否启用 RSA 加密
     */
    private Boolean enabled;

    public RsaPublicKeyVO() {
    }

    public RsaPublicKeyVO(String uuid, String publicKey, Boolean enabled) {
        this.uuid = uuid;
        this.publicKey = publicKey;
        this.enabled = enabled;
    }

    public String getUuid() {
        return uuid;
    }

    public void setUuid(String uuid) {
        this.uuid = uuid;
    }

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String toString() {
        return "RsaPublicKeyVO{" +
                "uuid='" + uuid + '\'' +
                ", publicKey='" + (publicKey != null ? publicKey.substring(0, Math.min(50, publicKey.length())) + "..." : null) + '\'' +
                ", enabled=" + enabled +
                '}';
    }
}

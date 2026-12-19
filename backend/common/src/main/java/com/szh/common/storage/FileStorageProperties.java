package com.szh.common.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 文件存储系统配置。
 */
@Component
@ConfigurationProperties(prefix = "file-storage")
public class FileStorageProperties {

    /**
     * 存储系统类型：ruoyi、eos 或客户自定义值。
     */
    private String type = "ruoyi";

    /**
     * 若依本地文件系统访问域名。为空时使用当前请求域名。
     */
    private String ruoyiDomain = "";

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getRuoyiDomain() {
        return ruoyiDomain;
    }

    public void setRuoyiDomain(String ruoyiDomain) {
        this.ruoyiDomain = ruoyiDomain;
    }
}

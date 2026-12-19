package com.szh.common.eos.domain;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "EOS 上传结果")
public class EosUploadResult {

    @Schema(description = "桶名称")
    private String bucket;

    @Schema(description = "对象在桶内的存储键")
    private String objectKey;

    @Schema(description = "公共访问地址或临时预签名访问地址")
    private String url;

    @Schema(description = "原始文件名")
    private String originalFilename;

    @Schema(description = "内容类型")
    private String contentType;

    @Schema(description = "文件大小，单位字节")
    private Long fileSize;

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public void setOriginalFilename(String originalFilename) {
        this.originalFilename = originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }
}

package com.szh.common.eos.domain;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "EOS Base64 upload request")
public class EosBase64UploadRequest {

    @Schema(description = "File Base64 content, supports plain Base64 or data:*;base64,...")
    private String base64;

    @Schema(description = "Optional original filename, used to infer file extension")
    private String fileName;

    @Schema(description = "Optional MIME type, for example application/pdf or image/png")
    private String contentType;

    @Schema(description = "Business directory, for example avatar or goods. Final key: eos.profile-dir/businessDir/yyyyMMdd/file")
    private String businessDir;

    public String getBase64() {
        return base64;
    }

    public void setBase64(String base64) {
        this.base64 = base64;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getBusinessDir() {
        return businessDir;
    }

    public void setBusinessDir(String businessDir) {
        this.businessDir = businessDir;
    }

    @Deprecated
    public String getKeyPrefix() {
        return businessDir;
    }

    @Deprecated
    public void setKeyPrefix(String keyPrefix) {
        this.businessDir = keyPrefix;
    }
}

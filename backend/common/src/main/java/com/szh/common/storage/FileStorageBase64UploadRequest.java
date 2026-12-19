package com.szh.common.storage;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Base64 文件上传请求")
public class FileStorageBase64UploadRequest {

    @Schema(description = "Base64 内容，支持纯 Base64 或 data:*;base64,...")
    private String base64;

    @Schema(description = "原始文件名，用于推断文件后缀")
    private String fileName;

    @Schema(description = "MIME 类型，例如 application/pdf 或 image/png")
    private String contentType;

    @Schema(description = "业务目录，例如 avatar、product")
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
}

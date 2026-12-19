package com.szh.common.eos.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "eos")
public class EosProperties {

    private boolean enabled = false;
    private String endpoint = "";
    private String presignerEndpoint = "";
    private String region = "us-east-1";
    private String accessKey = "";
    private String secretKey = "";
    private String bucket = "";
    private boolean autoCreateBucket = true;
    private boolean publicReadBucketPolicy = true;
    private boolean pathStyleAccess = true;
    private String publicObjectUrlPrefix = "";
    private String defaultBusinessDir = "common";
    private String profileDir = "";
    private String uploadObjectAcl = "";
    private long presignedUrlDurationSeconds = 604800;
    private int httpConnectionTimeoutSeconds = 30;
    private int httpSocketTimeoutSeconds = 120;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getPresignerEndpoint() {
        return presignerEndpoint;
    }

    public void setPresignerEndpoint(String presignerEndpoint) {
        this.presignerEndpoint = presignerEndpoint;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public boolean isAutoCreateBucket() {
        return autoCreateBucket;
    }

    public void setAutoCreateBucket(boolean autoCreateBucket) {
        this.autoCreateBucket = autoCreateBucket;
    }

    public boolean isPublicReadBucketPolicy() {
        return publicReadBucketPolicy;
    }

    public void setPublicReadBucketPolicy(boolean publicReadBucketPolicy) {
        this.publicReadBucketPolicy = publicReadBucketPolicy;
    }

    public boolean isPathStyleAccess() {
        return pathStyleAccess;
    }

    public void setPathStyleAccess(boolean pathStyleAccess) {
        this.pathStyleAccess = pathStyleAccess;
    }

    public String getPublicObjectUrlPrefix() {
        return publicObjectUrlPrefix;
    }

    public void setPublicObjectUrlPrefix(String publicObjectUrlPrefix) {
        this.publicObjectUrlPrefix = publicObjectUrlPrefix;
    }

    public String getDefaultBusinessDir() {
        return defaultBusinessDir;
    }

    public void setDefaultBusinessDir(String defaultBusinessDir) {
        this.defaultBusinessDir = defaultBusinessDir;
    }

    public String getProfileDir() {
        return profileDir;
    }

    public void setProfileDir(String profileDir) {
        this.profileDir = profileDir;
    }

    public String getUploadObjectAcl() {
        return uploadObjectAcl;
    }

    public void setUploadObjectAcl(String uploadObjectAcl) {
        this.uploadObjectAcl = uploadObjectAcl;
    }

    public long getPresignedUrlDurationSeconds() {
        return presignedUrlDurationSeconds;
    }

    public void setPresignedUrlDurationSeconds(long presignedUrlDurationSeconds) {
        this.presignedUrlDurationSeconds = presignedUrlDurationSeconds;
    }

    public int getHttpConnectionTimeoutSeconds() {
        return httpConnectionTimeoutSeconds;
    }

    public void setHttpConnectionTimeoutSeconds(int httpConnectionTimeoutSeconds) {
        this.httpConnectionTimeoutSeconds = httpConnectionTimeoutSeconds;
    }

    public int getHttpSocketTimeoutSeconds() {
        return httpSocketTimeoutSeconds;
    }

    public void setHttpSocketTimeoutSeconds(int httpSocketTimeoutSeconds) {
        this.httpSocketTimeoutSeconds = httpSocketTimeoutSeconds;
    }
}

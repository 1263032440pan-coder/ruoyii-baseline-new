package com.szh.common.eos.service;

import com.szh.common.eos.config.EosProperties;
import com.szh.common.eos.domain.EosBase64UploadRequest;
import com.szh.common.eos.domain.EosDownloadResult;
import com.szh.common.eos.domain.EosUploadResult;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.file.FileUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import jakarta.annotation.Resource;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class EosUploadService {

    private static final ZoneId UPLOAD_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String DATE_FOLDER_PREFIX = "";
    private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";

    private final Set<String> initializedBuckets = ConcurrentHashMap.newKeySet();

    @Resource
    private EosProperties eosProperties;

    @Resource
    private ObjectProvider<S3Client> s3ClientProvider;

    @Resource
    private ObjectProvider<S3Presigner> s3PresignerProvider;

    @Resource
    private Environment environment;

    public EosUploadResult upload(MultipartFile file) {
        return upload(file, null);
    }

    public EosUploadResult upload(MultipartFile file, String businessDir) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("上传文件不能为空");
        }
        try {
            return uploadBytes(file.getBytes(), file.getOriginalFilename(), file.getContentType(), businessDir);
        } catch (IOException e) {
            throw new ServiceException("读取上传文件失败：" + e.getMessage());
        }
    }

    public EosUploadResult uploadBase64(EosBase64UploadRequest request) {
        if (request == null || StringUtils.isBlank(request.getBase64())) {
            throw new ServiceException("Base64 内容不能为空");
        }
        String raw = request.getBase64().trim();
        String contentType = resolveContentType(request.getContentType(), raw);
        byte[] bytes = decodeBase64(raw);
        if (bytes.length == 0) {
            throw new ServiceException("Base64 解码后的文件不能为空");
        }
        return uploadBytes(bytes, request.getFileName(), contentType, request.getBusinessDir());
    }

    public EosUploadResult uploadBytes(byte[] bytes, String originalFilename, String contentType, String businessDir) {
        if (bytes == null || bytes.length == 0) {
            throw new ServiceException("上传内容不能为空");
        }
        S3Client client = requireClient();
        String bucketName = resolveBucketName();
        ensureBucketReady(client, bucketName);
        String finalContentType = normalizeContentType(contentType);
        String objectKey = buildObjectKey(businessDir, originalFilename, finalContentType);

        PutObjectRequest.Builder requestBuilder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(objectKey)
                .contentLength((long) bytes.length)
                .contentType(finalContentType);
        applyUploadObjectAcl(requestBuilder);

        try {
            client.putObject(requestBuilder.build(), RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            throw translateSdkException(e);
        }

        EosUploadResult result = new EosUploadResult();
        result.setBucket(bucketName);
        result.setObjectKey(objectKey);
        result.setUrl(resolveAccessUrl(bucketName, objectKey));
        result.setOriginalFilename(originalFilename);
        result.setContentType(finalContentType);
        result.setFileSize((long) bytes.length);
        return result;
    }

    public EosDownloadResult download(String objectKey) {
        S3Client client = requireClient();
        String bucketName = resolveBucketName();
        String normalizedObjectKey = normalizeObjectKey(objectKey);
        try {
            ResponseInputStream<GetObjectResponse> responseInputStream = client.getObject(GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(normalizedObjectKey)
                    .build());
            GetObjectResponse response = responseInputStream.response();
            EosDownloadResult result = new EosDownloadResult();
            result.setObjectKey(normalizedObjectKey);
            result.setFileName(FileUtils.getName(normalizedObjectKey));
            result.setContentType(response.contentType());
            result.setContentLength(response.contentLength());
            result.setInputStream(responseInputStream);
            return result;
        } catch (SdkException e) {
            throw translateSdkException(e);
        }
    }

    public void delete(String objectKey) {
        S3Client client = requireClient();
        String bucketName = resolveBucketName();
        String normalizedObjectKey = normalizeObjectKey(objectKey);
        try {
            client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(normalizedObjectKey)
                    .build());
        } catch (SdkException e) {
            throw translateSdkException(e);
        }
    }

    private S3Client requireClient() {
        if (!eosProperties.isEnabled()) {
            throw new ServiceException("EOS 未启用，请设置 eos.enabled=true 并配置 endpoint、bucket 和密钥");
        }
        S3Client client = s3ClientProvider.getIfAvailable();
        if (client == null) {
            throw new ServiceException("EOS S3 客户端未初始化");
        }
        return client;
    }

    private String resolveAccessUrl(String bucketName, String objectKey) {
        String publicPrefix = trimTrailingSlash(eosProperties.getPublicObjectUrlPrefix());
        if (StringUtils.isNotBlank(publicPrefix)) {
            return publicPrefix + "/" + trimLeadingSlash(objectKey);
        }
        S3Presigner presigner = s3PresignerProvider.getIfAvailable();
        if (presigner == null) {
            return null;
        }
        long seconds = Math.max(60, eosProperties.getPresignedUrlDurationSeconds());
        GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofSeconds(seconds))
                .getObjectRequest(builder -> builder.bucket(bucketName).key(objectKey))
                .build();
        try {
            return presigner.presignGetObject(request).url().toExternalForm();
        } catch (SdkException e) {
            throw translateSdkException(e);
        }
    }

    private String buildObjectKey(String businessDir, String originalFilename, String contentType) {
        String profile = resolveProfileName();
        String normalizedBusinessDir = normalizeBusinessDir(businessDir, profile, resolveProjectName());
        String day = LocalDate.now(UPLOAD_ZONE).format(DateTimeFormatter.BASIC_ISO_DATE);
        String ext = extensionFromFilenameOrContentType(originalFilename, contentType);
        return profile + "/"
                + normalizedBusinessDir + "/"
                + DATE_FOLDER_PREFIX + day + "/"
                + UUID.randomUUID().toString().replace("-", "")
                + "." + ext;
    }

    private String resolveBucketName() {
        String bucket = firstNotBlank(
                eosProperties.getBucket(),
                environment.getProperty("spring.application.name"),
                environment.getProperty("platform.name"));
        if (StringUtils.isBlank(bucket)) {
            throw new ServiceException("EOS bucket is empty, configure eos.bucket or spring.application.name");
        }
        return bucket.trim();
    }

    private void ensureBucketReady(S3Client client, String bucketName) {
        if (!eosProperties.isAutoCreateBucket() && !eosProperties.isPublicReadBucketPolicy()) {
            return;
        }
        if (!initializedBuckets.add(bucketName)) {
            return;
        }
        try {
            if (eosProperties.isAutoCreateBucket()) {
                ensureBucketExists(client, bucketName);
            }
            if (eosProperties.isPublicReadBucketPolicy()) {
                applyPublicReadBucketPolicy(client, bucketName);
            }
        } catch (RuntimeException e) {
            initializedBuckets.remove(bucketName);
            throw e;
        }
    }

    private void ensureBucketExists(S3Client client, String bucketName) {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(bucketName).build());
            return;
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                throw new ServiceException("Check EOS bucket failed: " + s3ErrorMessage(e));
            }
        }
        try {
            client.createBucket(CreateBucketRequest.builder().bucket(bucketName).build());
        } catch (S3Exception e) {
            if (e.statusCode() == 409 && s3ErrorCode(e).contains("AlreadyOwnedByYou")) {
                return;
            }
            throw new ServiceException("Create EOS bucket failed "
                    + s3ErrorMessage(e));
        }
    }

    private void applyPublicReadBucketPolicy(S3Client client, String bucketName) {
        try {
            client.putBucketPolicy(PutBucketPolicyRequest.builder()
                    .bucket(bucketName)
                    .policy(publicReadPolicy(bucketName))
                    .build());
        } catch (S3Exception e) {
            throw new ServiceException("Set EOS public-read bucket policy failed, check access-key permissions: "
                    + s3ErrorMessage(e));
        }
    }

    private String resolveProjectName() {
        return firstNotBlank(
                environment.getProperty("spring.application.name"),
                environment.getProperty("xzmobile.name"),
                eosProperties.getBucket());
    }

    private String resolveProfileName() {
        String profile = eosProperties.getProfileDir();
        if (StringUtils.isBlank(profile)) {
            throw new ServiceException("EOS profile-dir 不能为空，请配置 eos.profile-dir");
        }
        return sanitizePathSegment(profile, "profile");
    }

    private String normalizeBusinessDir(String businessDir, String profile, String projectName) {
        if (StringUtils.isBlank(businessDir)) {
            throw new ServiceException("EOS businessDir is required, for example avatar or goods");
        }
        String normalized = businessDir.trim().replace('\\', '/');
        normalized = trimLeadingSlash(trimTrailingSlash(normalized));
        while (normalized.contains("//")) {
            normalized = normalized.replace("//", "/");
        }
        if (StringUtils.isBlank(normalized) || normalized.contains("..")) {
            throw new ServiceException("Invalid EOS businessDir");
        }
        String firstSegment = normalized.split("/", 2)[0];
        if (firstSegment.equalsIgnoreCase(profile)) {
            throw new ServiceException("businessDir must not include profile, profile is added automatically");
        }
        if (StringUtils.isNotBlank(projectName) && firstSegment.equalsIgnoreCase(projectName.trim())) {
            throw new ServiceException("businessDir must not include project name, bucket uses project name automatically");
        }
        for (String segment : normalized.split("/")) {
            sanitizePathSegment(segment, "businessDir");
        }
        return normalized;
    }

    private void applyUploadObjectAcl(PutObjectRequest.Builder requestBuilder) {
        String acl = eosProperties.getUploadObjectAcl();
        if (StringUtils.isBlank(acl) || "none".equalsIgnoreCase(acl.trim())) {
            return;
        }
        try {
            requestBuilder.acl(ObjectCannedACL.fromValue(acl.trim()));
        } catch (IllegalArgumentException e) {
            throw new ServiceException("无效的 eos.upload-object-acl：" + acl);
        }
    }

    private ServiceException translateSdkException(SdkException e) {
        if (e instanceof S3Exception s3Exception && s3Exception.statusCode() == 404) {
            return new ServiceException("EOS 文件不存在：" + s3ErrorMessage(s3Exception));
        }
        String message = e.getMessage() == null ? "" : e.getMessage();
        if (message.contains("Connect timed out") || message.contains("connect timed out")
                || message.contains("Connection refused") || message.contains("failed to connect")) {
            return new ServiceException("连接 EOS 失败，请检查 endpoint 网络是否可达：" + eosProperties.getEndpoint());
        }
        return new ServiceException("EOS 操作失败：" + message);
    }

    public String normalizeObjectKey(String objectKey) {
        if (StringUtils.isBlank(objectKey)) {
            throw new ServiceException("EOS objectKey 不能为空");
        }
        String normalized = objectKey.trim();
        int queryIndex = normalized.indexOf('?');
        if (queryIndex >= 0) {
            normalized = normalized.substring(0, queryIndex);
        }
        String publicPrefix = trimTrailingSlash(eosProperties.getPublicObjectUrlPrefix());
        if (StringUtils.isNotBlank(publicPrefix) && normalized.startsWith(publicPrefix)) {
            normalized = normalized.substring(publicPrefix.length());
        } else if (normalized.regionMatches(true, 0, "http://", 0, 7)
                || normalized.regionMatches(true, 0, "https://", 0, 8)) {
            try {
                normalized = new URI(normalized).getPath();
            } catch (URISyntaxException e) {
                throw new ServiceException("无效的 EOS 文件地址");
            }
        }
        normalized = trimLeadingSlash(normalized);
        if (StringUtils.isBlank(normalized) || normalized.contains("..")) {
            throw new ServiceException("无效的 EOS objectKey");
        }
        return normalized;
    }

    private static String publicReadPolicy(String bucketName) {
        return """
                {
                  "Version": "2012-10-17",
                  "Statement": [
                    {
                      "Effect": "Allow",
                      "Principal": "*",
                      "Action": "s3:GetObject",
                      "Resource": "arn:aws:s3:::%s/*"
                    }
                  ]
                }
                """.formatted(bucketName);
    }

    private static String s3ErrorCode(S3Exception e) {
        return e.awsErrorDetails() == null || e.awsErrorDetails().errorCode() == null
                ? ""
                : e.awsErrorDetails().errorCode();
    }

    private static String s3ErrorMessage(S3Exception e) {
        return e.awsErrorDetails() == null || e.awsErrorDetails().errorMessage() == null
                ? e.getMessage()
                : e.awsErrorDetails().errorMessage();
    }

    private static byte[] decodeBase64(String raw) {
        String data = raw.trim();
        int comma = data.indexOf(',');
        if (data.regionMatches(true, 0, "data:", 0, 5) && comma > 0) {
            data = data.substring(comma + 1);
        }
        data = data.replaceAll("\\s", "");
        try {
            if (data.contains("-") || data.contains("_")) {
                return Base64.getUrlDecoder().decode(padBase64(data));
            }
            return Base64.getDecoder().decode(padBase64(data));
        } catch (IllegalArgumentException e) {
            throw new ServiceException("无效的 Base64 内容");
        }
    }

    private static String resolveContentType(String contentType, String raw) {
        if (StringUtils.isNotBlank(contentType)) {
            return normalizeContentType(contentType);
        }
        if (raw.regionMatches(true, 0, "data:", 0, 5)) {
            int comma = raw.indexOf(',');
            int end = comma > 5 ? comma : raw.length();
            String metadata = raw.substring(5, end);
            for (String part : metadata.split(";")) {
                String value = part.trim();
                if (value.contains("/")) {
                    return normalizeContentType(value);
                }
            }
        }
        return DEFAULT_CONTENT_TYPE;
    }

    private static String extensionFromFilenameOrContentType(String fileName, String contentType) {
        if (StringUtils.isNotBlank(fileName)) {
            String filename = fileName.trim().toLowerCase(Locale.ROOT);
            int dot = filename.lastIndexOf('.');
            if (dot >= 0 && dot < filename.length() - 1) {
                return sanitizeExt(filename.substring(dot + 1));
            }
        }
        String normalizedContentType = normalizeContentType(contentType);
        if (StringUtils.isNotBlank(normalizedContentType) && !DEFAULT_CONTENT_TYPE.equals(normalizedContentType)) {
            return switch (normalizedContentType.toLowerCase(Locale.ROOT)) {
                case "image/jpeg", "image/jpg" -> "jpg";
                case "image/png" -> "png";
                case "image/gif" -> "gif";
                case "image/webp" -> "webp";
                case "image/bmp" -> "bmp";
                case "application/pdf" -> "pdf";
                case "text/plain" -> "txt";
                case "text/html" -> "html";
                case "text/css" -> "css";
                case "application/json" -> "json";
                case "application/xml", "text/xml" -> "xml";
                case "application/zip" -> "zip";
                case "application/gzip" -> "gz";
                case "application/x-tar" -> "tar";
                case "application/msword" -> "doc";
                case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx";
                case "application/vnd.ms-excel" -> "xls";
                case "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx";
                case "application/vnd.ms-powerpoint" -> "ppt";
                case "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx";
                default -> extensionFromGenericContentType(normalizedContentType);
            };
        }
        return "bin";
    }

    private static String normalizeContentType(String contentType) {
        if (StringUtils.isBlank(contentType)) {
            return DEFAULT_CONTENT_TYPE;
        }
        String value = contentType.trim();
        int semi = value.indexOf(';');
        if (semi >= 0) {
            value = value.substring(0, semi).trim();
        }
        return StringUtils.isBlank(value) ? DEFAULT_CONTENT_TYPE : value.toLowerCase(Locale.ROOT);
    }

    private static String extensionFromGenericContentType(String contentType) {
        int slash = contentType.indexOf('/');
        if (slash < 0 || slash == contentType.length() - 1) {
            return "bin";
        }
        String subtype = contentType.substring(slash + 1);
        int plus = subtype.lastIndexOf('+');
        if (plus >= 0 && plus < subtype.length() - 1) {
            subtype = subtype.substring(plus + 1);
        }
        if (subtype.startsWith("x-")) {
            subtype = subtype.substring(2);
        }
        if (subtype.startsWith("vnd.")) {
            return "bin";
        }
        return sanitizeExt(subtype);
    }

    private static String padBase64(String data) {
        int remainder = data.length() % 4;
        if (remainder == 0) {
            return data;
        }
        return data + "=".repeat(4 - remainder);
    }

    private static String sanitizeExt(String ext) {
        String result = ext.replaceAll("[^a-z0-9]", "");
        if (StringUtils.isBlank(result)) {
            return "bin";
        }
        return result.substring(0, Math.min(result.length(), 10));
    }

    private static String sanitizePathSegment(String value, String fieldName) {
        if (StringUtils.isBlank(value)) {
            throw new ServiceException("Invalid EOS " + fieldName);
        }
        String result = value.trim();
        if (".".equals(result) || "..".equals(result)
                || result.contains("\\") || result.contains("/")
                || result.contains(":")) {
            throw new ServiceException("Invalid EOS " + fieldName);
        }
        return result;
    }

    private static String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return "";
    }

    private static String trimTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String trimLeadingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.startsWith("/")) {
            result = result.substring(1);
        }
        return result;
    }
}

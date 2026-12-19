package com.szh.common.storage;

import com.szh.common.config.PlatformConfig;
import com.szh.common.eos.config.EosProperties;
import com.szh.common.eos.domain.EosBase64UploadRequest;
import com.szh.common.eos.domain.EosDownloadResult;
import com.szh.common.eos.domain.EosUploadResult;
import com.szh.common.eos.service.EosUploadService;
import com.szh.common.exception.ServiceException;
import com.szh.common.utils.DateUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.file.FileUploadUtils;
import com.szh.common.utils.file.FileUtils;
import com.szh.common.utils.file.MimeTypeUtils;
import com.szh.common.utils.uuid.IdUtils;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.FilenameUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;

/**
 * 文件存储系统统一入口。
 */
@Service
public class FileStorageService {

    private static final String STORAGE_RUOYI = "ruoyi";
    private static final String STORAGE_EOS = "eos";

    @Resource
    private FileStorageProperties fileStorageProperties;

    @Resource
    private EosUploadService eosUploadService;

    @Resource
    private EosProperties eosProperties;

    public FileStorageUploadResult upload(MultipartFile file, String serverUrl, String businessDir) throws IOException {
        String storageType = currentStorageType();
        if (STORAGE_EOS.equals(storageType)) {
            return uploadToEos(file, businessDir);
        }
        if (STORAGE_RUOYI.equals(storageType)) {
            return uploadToRuoyi(file, serverUrl);
        }
        return handleCustomerUpload(file, serverUrl, businessDir, storageType);
    }

    public FileStorageUploadResult uploadBase64(FileStorageBase64UploadRequest request, String serverUrl)
            throws IOException {
        String storageType = currentStorageType();
        if (STORAGE_EOS.equals(storageType)) {
            return uploadBase64ToEos(request);
        }
        if (STORAGE_RUOYI.equals(storageType)) {
            return uploadBase64ToRuoyi(request, serverUrl);
        }
        return handleCustomerBase64Upload(request, serverUrl, storageType);
    }

    public void download(String fileName, boolean delete, HttpServletResponse response) throws IOException {
        String storageType = currentStorageType();
        if (STORAGE_EOS.equals(storageType)) {
            downloadFromEos(fileName, delete, response);
            return;
        }
        if (STORAGE_RUOYI.equals(storageType)) {
            downloadFromRuoyi(fileName, delete, response);
            return;
        }
        handleCustomerDownload(fileName, delete, response, storageType);
    }

    public void downloadResource(String resource, HttpServletResponse response) throws IOException {
        String storageType = currentStorageType();
        if (STORAGE_EOS.equals(storageType)) {
            downloadFromEos(resource, false, response);
            return;
        }
        if (STORAGE_RUOYI.equals(storageType)) {
            downloadResourceFromRuoyi(resource, response);
            return;
        }
        handleCustomerResourceDownload(resource, response, storageType);
    }

    private FileStorageUploadResult uploadToRuoyi(MultipartFile file, String serverUrl) throws IOException {
        String fileName = FileUploadUtils.upload(PlatformConfig.getUploadPath(), file);
        FileStorageUploadResult result = new FileStorageUploadResult();
        result.setUrl(appendUrl(resolveRuoyiDomain(serverUrl), fileName));
        result.setFileName(fileName);
        result.setNewFileName(FileUtils.getName(fileName));
        result.setOriginalFilename(file.getOriginalFilename());
        return result;
    }

    private FileStorageUploadResult uploadToEos(MultipartFile file, String businessDir) {
        EosUploadResult eosResult = eosUploadService.upload(file, resolveBusinessDir(businessDir));
        FileStorageUploadResult result = new FileStorageUploadResult();
        result.setUrl(eosResult.getUrl());
        result.setFileName(eosResult.getObjectKey());
        result.setNewFileName(FileUtils.getName(eosResult.getObjectKey()));
        result.setOriginalFilename(eosResult.getOriginalFilename());
        return result;
    }

    private FileStorageUploadResult uploadBase64ToRuoyi(FileStorageBase64UploadRequest request, String serverUrl)
            throws IOException {
        if (request == null || StringUtils.isBlank(request.getBase64())) {
            throw new ServiceException("Base64 内容不能为空");
        }
        byte[] bytes = decodeBase64(request.getBase64());
        if (bytes.length == 0) {
            throw new ServiceException("Base64 解码后的文件不能为空");
        }
        if (bytes.length > FileUploadUtils.DEFAULT_MAX_SIZE) {
            throw new ServiceException("上传文件大小不能超过 "
                    + FileUploadUtils.DEFAULT_MAX_SIZE / 1024 / 1024 + "MB");
        }
        String extension = resolveExtension(request.getFileName(), request.getContentType());
        if (!FileUploadUtils.isAllowedExtension(extension, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION)) {
            throw new ServiceException("不支持的文件类型：" + extension);
        }
        String fileName = DateUtils.datePath() + "/" + IdUtils.fastSimpleUUID() + "." + extension;
        try (FileOutputStream outputStream = new FileOutputStream(
                FileUploadUtils.getAbsoluteFile(PlatformConfig.getUploadPath(), fileName))) {
            outputStream.write(bytes);
        }
        String pathFileName = FileUploadUtils.getPathFileName(PlatformConfig.getUploadPath(), fileName);

        FileStorageUploadResult result = new FileStorageUploadResult();
        result.setUrl(appendUrl(resolveRuoyiDomain(serverUrl), pathFileName));
        result.setFileName(pathFileName);
        result.setNewFileName(FileUtils.getName(pathFileName));
        result.setOriginalFilename(request.getFileName());
        return result;
    }

    private FileStorageUploadResult uploadBase64ToEos(FileStorageBase64UploadRequest request) {
        EosUploadResult eosResult = eosUploadService.uploadBase64(toEosBase64Request(request));
        FileStorageUploadResult result = new FileStorageUploadResult();
        result.setUrl(eosResult.getUrl());
        result.setFileName(eosResult.getObjectKey());
        result.setNewFileName(FileUtils.getName(eosResult.getObjectKey()));
        result.setOriginalFilename(eosResult.getOriginalFilename());
        return result;
    }

    private void downloadFromRuoyi(String fileName, boolean delete, HttpServletResponse response) throws IOException {
        if (!FileUtils.checkAllowDownload(fileName)) {
            throw new ServiceException(StringUtils.format("文件名称({})非法，不允许下载。 ", fileName));
        }
        String realFileName = System.currentTimeMillis() + fileName.substring(fileName.indexOf("_") + 1);
        String filePath = PlatformConfig.getDownloadPath() + fileName;

        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        FileUtils.setAttachmentResponseHeader(response, realFileName);
        FileUtils.writeBytes(filePath, response.getOutputStream());
        if (delete) {
            FileUtils.deleteFile(filePath);
        }
    }

    private void downloadResourceFromRuoyi(String resource, HttpServletResponse response) throws IOException {
        if (!FileUtils.checkAllowDownload(resource)) {
            throw new ServiceException(StringUtils.format("资源文件({})非法，不允许下载。 ", resource));
        }
        String downloadPath = PlatformConfig.getProfile() + FileUtils.stripPrefix(resource);
        String downloadName = StringUtils.substringAfterLast(downloadPath, "/");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        FileUtils.setAttachmentResponseHeader(response, downloadName);
        FileUtils.writeBytes(downloadPath, response.getOutputStream());
    }

    private void downloadFromEos(String objectKey, boolean delete, HttpServletResponse response) throws IOException {
        String normalizedObjectKey = eosUploadService.normalizeObjectKey(objectKey);
        if (!FileUtils.checkAllowDownload(normalizedObjectKey)) {
            throw new ServiceException(StringUtils.format("文件名称({})非法，不允许下载。 ", normalizedObjectKey));
        }
        try (EosDownloadResult downloadResult = eosUploadService.download(normalizedObjectKey)) {
            response.setContentType(resolveContentType(downloadResult.getContentType()));
            FileUtils.setAttachmentResponseHeader(response, downloadResult.getFileName());
            IOUtils.copy(downloadResult.getInputStream(), response.getOutputStream());
        }
        if (delete) {
            eosUploadService.delete(normalizedObjectKey);
        }
    }

    /**
     * 客户自定义文件上传处理预留入口。
     */
    protected FileStorageUploadResult handleCustomerUpload(
            MultipartFile file,
            String serverUrl,
            String businessDir,
            String storageType) {
        throw new ServiceException("当前文件存储系统为 " + storageType + "，请在 handleCustomerUpload 中对接客户文件上传逻辑");
    }

    /**
     * 客户自定义 Base64 文件上传处理预留入口。
     */
    protected FileStorageUploadResult handleCustomerBase64Upload(
            FileStorageBase64UploadRequest request,
            String serverUrl,
            String storageType) {
        throw new ServiceException("当前文件存储系统为 " + storageType + "，请在 handleCustomerBase64Upload 中对接客户 Base64 文件上传逻辑");
    }

    /**
     * 客户自定义文件下载处理预留入口。
     */
    protected void handleCustomerDownload(
            String fileName,
            boolean delete,
            HttpServletResponse response,
            String storageType) {
        throw new ServiceException("当前文件存储系统为 " + storageType + "，请在 handleCustomerDownload 中对接客户文件下载逻辑");
    }

    /**
     * 客户自定义资源下载处理预留入口。
     */
    protected void handleCustomerResourceDownload(
            String resource,
            HttpServletResponse response,
            String storageType) {
        throw new ServiceException("当前文件存储系统为 " + storageType + "，请在 handleCustomerResourceDownload 中对接客户资源下载逻辑");
    }

    private String currentStorageType() {
        String storageType = fileStorageProperties.getType();
        return StringUtils.isBlank(storageType) ? STORAGE_RUOYI : storageType.trim().toLowerCase();
    }

    private String resolveBusinessDir(String businessDir) {
        if (StringUtils.isNotBlank(businessDir)) {
            return businessDir;
        }
        String defaultBusinessDir = eosProperties.getDefaultBusinessDir();
        return StringUtils.isBlank(defaultBusinessDir) ? "common" : defaultBusinessDir;
    }

    private EosBase64UploadRequest toEosBase64Request(FileStorageBase64UploadRequest request) {
        EosBase64UploadRequest eosRequest = new EosBase64UploadRequest();
        if (request != null) {
            eosRequest.setBase64(request.getBase64());
            eosRequest.setFileName(request.getFileName());
            eosRequest.setContentType(request.getContentType());
            eosRequest.setBusinessDir(resolveBusinessDir(request.getBusinessDir()));
        } else {
            eosRequest.setBusinessDir(resolveBusinessDir(null));
        }
        return eosRequest;
    }

    private String resolveRuoyiDomain(String serverUrl) {
        String ruoyiDomain = fileStorageProperties.getRuoyiDomain();
        return StringUtils.isBlank(ruoyiDomain) ? serverUrl : ruoyiDomain.trim();
    }

    private static String appendUrl(String serverUrl, String fileName) {
        if (StringUtils.isBlank(serverUrl)) {
            return fileName;
        }
        if (StringUtils.isBlank(fileName)) {
            return serverUrl;
        }
        return trimTrailingSlash(serverUrl) + "/" + trimLeadingSlash(fileName);
    }

    private static String resolveContentType(String contentType) {
        return StringUtils.isBlank(contentType) ? MediaType.APPLICATION_OCTET_STREAM_VALUE : contentType;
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

    private static String resolveExtension(String fileName, String contentType) {
        String extension = FilenameUtils.getExtension(fileName);
        if (StringUtils.isNotBlank(extension)) {
            return sanitizeExtension(extension);
        }
        String normalizedContentType = StringUtils.isBlank(contentType)
                ? ""
                : contentType.trim().toLowerCase(Locale.ROOT);
        int semi = normalizedContentType.indexOf(';');
        if (semi >= 0) {
            normalizedContentType = normalizedContentType.substring(0, semi).trim();
        }
        return switch (normalizedContentType) {
            case "image/jpeg", "image/jpg" -> "jpg";
            case "image/png" -> "png";
            case "image/gif" -> "gif";
            case "image/webp" -> "webp";
            case "image/bmp" -> "bmp";
            case "application/pdf" -> "pdf";
            case "text/plain" -> "txt";
            case "application/json" -> "json";
            default -> "bin";
        };
    }

    private static String sanitizeExtension(String extension) {
        String result = extension.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (StringUtils.isBlank(result)) {
            return "bin";
        }
        return result.substring(0, Math.min(result.length(), 10));
    }

    private static String padBase64(String data) {
        int remainder = data.length() % 4;
        if (remainder == 0) {
            return data;
        }
        return data + "=".repeat(4 - remainder);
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

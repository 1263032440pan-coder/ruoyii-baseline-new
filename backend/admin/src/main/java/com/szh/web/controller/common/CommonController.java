package com.szh.web.controller.common;

import com.szh.common.core.domain.AjaxResult;
import com.szh.common.storage.FileStorageBase64UploadRequest;
import com.szh.common.storage.FileStorageService;
import com.szh.common.storage.FileStorageUploadResult;
import com.szh.common.utils.StringUtils;
import com.szh.framework.config.ServerConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用请求处理
 *
 * @author admin
 */
@RestController
@RequestMapping("/common")
public class CommonController {
    private static final Logger log = LoggerFactory.getLogger(CommonController.class);
    private static final String FILE_DELIMITER = ",";
    @Autowired
    private ServerConfig serverConfig;

    @Autowired
    private FileStorageService fileStorageService;

    /**
     * 通用下载请求
     *
     * @param fileName 文件名称
     * @param delete   是否删除
     */
    @GetMapping("/download")
    public void fileDownload(String fileName, Boolean delete, HttpServletResponse response, HttpServletRequest request) {
        try {
            fileStorageService.download(fileName, Boolean.TRUE.equals(delete), response);
        } catch (Exception e) {
            log.error("下载文件失败", e);
        }
    }

    /**
     * 通用上传请求（单个）
     */
    @PostMapping("/upload")
    public AjaxResult uploadFile(MultipartFile file,
                                 @RequestParam(value = "businessDir", required = false) String businessDir)
            throws Exception {
        try {
            FileStorageUploadResult uploadResult = fileStorageService.upload(file, serverConfig.getUrl(), businessDir);
            AjaxResult ajax = AjaxResult.success();
            putUploadResult(ajax, uploadResult);
            return ajax;
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 通用上传请求（多个）
     */
    @PostMapping("/uploads")
    public AjaxResult uploadFiles(List<MultipartFile> files,
                                  @RequestParam(value = "businessDir", required = false) String businessDir)
            throws Exception {
        try {
            List<String> urls = new ArrayList<String>();
            List<String> fileNames = new ArrayList<String>();
            List<String> newFileNames = new ArrayList<String>();
            List<String> originalFilenames = new ArrayList<String>();
            for (MultipartFile file : files) {
                FileStorageUploadResult uploadResult = fileStorageService.upload(file, serverConfig.getUrl(), businessDir);
                urls.add(uploadResult.getUrl());
                fileNames.add(uploadResult.getFileName());
                newFileNames.add(uploadResult.getNewFileName());
                originalFilenames.add(uploadResult.getOriginalFilename());
            }
            AjaxResult ajax = AjaxResult.success();
            ajax.put("urls", StringUtils.join(urls, FILE_DELIMITER));
            ajax.put("fileNames", StringUtils.join(fileNames, FILE_DELIMITER));
            ajax.put("newFileNames", StringUtils.join(newFileNames, FILE_DELIMITER));
            ajax.put("originalFilenames", StringUtils.join(originalFilenames, FILE_DELIMITER));
            return ajax;
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 通用上传请求（Base64）
     */
    @PostMapping(value = "/upload/base64", consumes = MediaType.APPLICATION_JSON_VALUE)
    public AjaxResult uploadBase64(@RequestBody FileStorageBase64UploadRequest request) {
        try {
            FileStorageUploadResult uploadResult = fileStorageService.uploadBase64(request, serverConfig.getUrl());
            AjaxResult ajax = AjaxResult.success();
            putUploadResult(ajax, uploadResult);
            return ajax;
        } catch (Exception e) {
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 本地资源通用下载
     */
    @GetMapping("/download/resource")
    public void resourceDownload(String resource, HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        try {
            fileStorageService.downloadResource(resource, response);
        } catch (Exception e) {
            log.error("下载文件失败", e);
        }
    }

    private void putUploadResult(AjaxResult ajax, FileStorageUploadResult uploadResult) {
        ajax.put("url", uploadResult.getUrl());
        ajax.put("fileName", uploadResult.getFileName());
        ajax.put("newFileName", uploadResult.getNewFileName());
        ajax.put("originalFilename", uploadResult.getOriginalFilename());
    }
}

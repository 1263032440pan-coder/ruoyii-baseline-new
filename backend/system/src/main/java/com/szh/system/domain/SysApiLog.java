package com.szh.system.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.szh.common.core.domain.BaseEntity;

import java.util.Date;

/**
 * 全局接口调试日志 sys_api_log
 *
 * @author admin
 */
public class SysApiLog extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 日志主键 */
    private Long logId;

    /** 请求 URI */
    private String requestUri;

    /** HTTP 方法 */
    private String httpMethod;

    /**
     * 请求入参汇总（JSON）：queryString、parameters(map)、body(文本)
     */
    private String requestParam;

    /** 响应体 */
    private String responseBody;

    /** HTTP 状态码 */
    private Integer httpStatus;

    /** 0 正常，1 异常 */
    private Integer status;

    /** 异常简要信息 */
    private String errorMsg;

    /** 操作人用户名 */
    private String operName;

    /** 客户端 IP */
    private String operIp;

    /** 耗时毫秒 */
    private Long costTime;

    /** 入库时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date operTime;

    public Long getLogId() {
        return logId;
    }

    public void setLogId(Long logId) {
        this.logId = logId;
    }

    public String getRequestUri() {
        return requestUri;
    }

    public void setRequestUri(String requestUri) {
        this.requestUri = requestUri;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public void setHttpMethod(String httpMethod) {
        this.httpMethod = httpMethod;
    }

    public String getRequestParam() {
        return requestParam;
    }

    public void setRequestParam(String requestParam) {
        this.requestParam = requestParam;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public void setResponseBody(String responseBody) {
        this.responseBody = responseBody;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public String getErrorMsg() {
        return errorMsg;
    }

    public void setErrorMsg(String errorMsg) {
        this.errorMsg = errorMsg;
    }

    public String getOperName() {
        return operName;
    }

    public void setOperName(String operName) {
        this.operName = operName;
    }

    public String getOperIp() {
        return operIp;
    }

    public void setOperIp(String operIp) {
        this.operIp = operIp;
    }

    public Long getCostTime() {
        return costTime;
    }

    public void setCostTime(Long costTime) {
        this.costTime = costTime;
    }

    public Date getOperTime() {
        return operTime;
    }

    public void setOperTime(Date operTime) {
        this.operTime = operTime;
    }
}

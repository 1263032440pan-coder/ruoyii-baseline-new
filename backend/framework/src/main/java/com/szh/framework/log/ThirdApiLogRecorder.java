package com.szh.framework.log;

import com.szh.common.core.text.Convert;
import com.szh.common.utils.StringUtils;
import com.szh.framework.log.internal.ApiLogConfigReader;
import com.szh.framework.log.internal.ApiPayloadClipper;
import com.szh.framework.manager.AsyncManager;
import com.szh.framework.manager.factory.AsyncFactory;
import com.szh.system.domain.SysThirdApiLog;
import com.szh.system.service.ISysConfigService;
import org.springframework.stereotype.Component;

/**
 * 预留的第三方/outbound HTTP 入库入口：业务在完成一次外部调用后可提交一条 {@link SysThirdApiLog}
 * ，是否真正写库取决于 {@link com.szh.common.constant.Constants#SYS_CONFIG_THIRD_API_LOG_ENABLED}
 * ，失败不会向外抛异常。
 *
 * @author admin
 */
@Component
public class ThirdApiLogRecorder {

    private final ISysConfigService configService;

    public ThirdApiLogRecorder(ISysConfigService configService) {
        this.configService = configService;
    }

    /**
     * 异步记录一条三方调用明细（字段过长会截断；开关关闭时为 no-op）。
     */
    public void submit(SysThirdApiLog payload) {
        if (payload == null) {
            return;
        }
        if (!ApiLogConfigReader.isThirdApiLoggingEnabled(configService)) {
            return;
        }
        try {
            SysThirdApiLog copy = sanitize(copyOf(payload));
            AsyncManager.me().execute(AsyncFactory.recordThirdApi(copy));
        } catch (Exception ignored) {
            // best-effort
        }
    }

    /**
     * 与 {@link #submit(SysThirdApiLog)} 相同，但可从任意位置拿到 Spring Bean 后调用；
     * 若在非 Spring Bean 场景中请直接注入 {@link ThirdApiLogRecorder}。
     */
    public static void submitBestEffort(ISysConfigService configService, SysThirdApiLog payload) {
        if (configService == null || payload == null) {
            return;
        }
        if (!ApiLogConfigReader.isThirdApiLoggingEnabled(configService)) {
            return;
        }
        try {
            SysThirdApiLog copy = sanitize(copyOf(payload));
            AsyncManager.me().execute(AsyncFactory.recordThirdApi(copy));
        } catch (Exception ignored) {
        }
    }

    private static SysThirdApiLog copyOf(SysThirdApiLog s) {
        SysThirdApiLog t = new SysThirdApiLog();
        t.setProviderCode(s.getProviderCode());
        t.setApiAlias(s.getApiAlias());
        t.setRequestUrl(s.getRequestUrl());
        t.setHttpMethod(s.getHttpMethod());
        t.setRequestHeaders(s.getRequestHeaders());
        t.setRequestBody(s.getRequestBody());
        t.setResponseBody(s.getResponseBody());
        t.setHttpStatus(s.getHttpStatus());
        t.setStatus(s.getStatus());
        t.setErrorMsg(s.getErrorMsg());
        t.setBizTrace(s.getBizTrace());
        t.setCostTime(s.getCostTime());
        return t;
    }

    private static SysThirdApiLog sanitize(SysThirdApiLog row) {
        row.setProviderCode(StringUtils.substring(Convert.toStr(row.getProviderCode(), ""), 0, 64));
        row.setApiAlias(StringUtils.substring(Convert.toStr(row.getApiAlias(), ""), 0, 128));
        row.setRequestUrl(StringUtils.substring(Convert.toStr(row.getRequestUrl(), ""), 0, 1024));
        row.setHttpMethod(StringUtils.substring(Convert.toStr(row.getHttpMethod(), ""), 0, 16));
        row.setBizTrace(StringUtils.substring(Convert.toStr(row.getBizTrace(), ""), 0, 128));
        row.setRequestHeaders(ApiPayloadClipper.clip(row.getRequestHeaders()));
        row.setRequestBody(ApiPayloadClipper.clip(row.getRequestBody()));
        row.setResponseBody(ApiPayloadClipper.clip(row.getResponseBody()));
        row.setErrorMsg(ApiPayloadClipper.clip(Convert.toStr(row.getErrorMsg(), ""), 2000));
        if (row.getHttpStatus() == null) {
            row.setHttpStatus(0);
        }
        if (row.getStatus() == null) {
            row.setStatus(0);
        }
        if (row.getCostTime() == null) {
            row.setCostTime(0L);
        }
        return row;
    }
}

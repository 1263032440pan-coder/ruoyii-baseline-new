package com.szh.framework.security.multiauth;

import com.szh.framework.log.ThirdApiLogRecorder;
import com.szh.system.domain.SysThirdApiLog;
import com.xzmobile.platform.multiauth.http.MultiAuthOutboundHttpEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 监听 Starter 发布的出站 HTTP 脱敏审计事件 {@link MultiAuthOutboundHttpEvent}，
 * 并转交宿主现有的 {@link ThirdApiLogRecorder} 异步写入 {@code sys_third_api_log}。
 */
@Component
public class RuoyiMultiAuthEventListener {

    private final ThirdApiLogRecorder thirdApiLogRecorder;

    public RuoyiMultiAuthEventListener(ThirdApiLogRecorder thirdApiLogRecorder) {
        this.thirdApiLogRecorder = thirdApiLogRecorder;
    }

    @EventListener
    public void onOutboundHttp(MultiAuthOutboundHttpEvent event) {
        if (event == null) {
            return;
        }
        SysThirdApiLog log = new SysThirdApiLog();
        log.setProviderCode(event.getChannel());
        log.setApiAlias("multi-auth:" + (event.getChannel() != null ? event.getChannel() : "unknown"));
        log.setRequestUrl(event.getMaskedUrl());
        log.setHttpMethod(event.getMethod());
        log.setRequestBody(event.getMaskedRequestBody());
        log.setResponseBody(event.getMaskedResponseBody());
        log.setHttpStatus(event.getStatusCode() != null ? event.getStatusCode() : 0);
        boolean success = event.getErrorMessage() == null
                && event.getStatusCode() != null
                && event.getStatusCode() >= 200
                && event.getStatusCode() < 400;
        log.setStatus(success ? 0 : 1);
        log.setErrorMsg(event.getErrorMessage());
        log.setCostTime(event.getDurationMs());
        thirdApiLogRecorder.submit(log);
    }
}

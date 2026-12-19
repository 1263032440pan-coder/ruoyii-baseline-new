package com.szh.system.service;

import com.szh.system.domain.SysThirdApiLog;

/**
 * 第三方接口调试日志（预留入库）
 *
 * @author admin
 */
public interface ISysThirdApiLogService {

    void insertThirdApiLog(SysThirdApiLog log);
}

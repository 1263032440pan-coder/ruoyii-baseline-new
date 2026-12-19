package com.szh.system.service;

import com.szh.system.domain.SysApiLog;

import java.util.List;

/**
 * 全局接口调试日志
 *
 * @author admin
 */
public interface ISysApiLogService {

    /**
     * 异步任务中调用入库
     */
    void insertApiLog(SysApiLog sysApiLog);

    List<SysApiLog> selectApiLogList(SysApiLog sysApiLog);

    SysApiLog selectApiLogById(Long logId);

    int deleteApiLogByIds(Long[] logIds);

    void cleanApiLog();
}

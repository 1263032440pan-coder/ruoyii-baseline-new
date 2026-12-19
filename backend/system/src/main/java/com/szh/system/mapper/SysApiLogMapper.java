package com.szh.system.mapper;

import com.szh.system.domain.SysApiLog;

import java.util.List;

/**
 * 全局接口调试日志 Mapper
 *
 * @author admin
 */
public interface SysApiLogMapper {

    /**
     * 入库
     */
    int insertApiLog(SysApiLog sysApiLog);

    List<SysApiLog> selectApiLogList(SysApiLog sysApiLog);

    SysApiLog selectApiLogById(Long logId);

    int deleteApiLogByIds(Long[] logIds);

    void cleanApiLog();
}

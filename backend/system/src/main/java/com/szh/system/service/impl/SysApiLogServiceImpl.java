package com.szh.system.service.impl;

import com.szh.system.domain.SysApiLog;
import com.szh.system.mapper.SysApiLogMapper;
import com.szh.system.service.ISysApiLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 全局接口调试日志
 *
 * @author admin
 */
@Service
public class SysApiLogServiceImpl implements ISysApiLogService {

    @Autowired
    private SysApiLogMapper sysApiLogMapper;

    @Override
    public void insertApiLog(SysApiLog sysApiLog) {
        sysApiLogMapper.insertApiLog(sysApiLog);
    }

    @Override
    public List<SysApiLog> selectApiLogList(SysApiLog sysApiLog) {
        return sysApiLogMapper.selectApiLogList(sysApiLog);
    }

    @Override
    public SysApiLog selectApiLogById(Long logId) {
        return sysApiLogMapper.selectApiLogById(logId);
    }

    @Override
    public int deleteApiLogByIds(Long[] logIds) {
        return sysApiLogMapper.deleteApiLogByIds(logIds);
    }

    @Override
    public void cleanApiLog() {
        sysApiLogMapper.cleanApiLog();
    }
}

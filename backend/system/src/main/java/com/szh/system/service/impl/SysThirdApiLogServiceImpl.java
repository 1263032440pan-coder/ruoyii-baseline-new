package com.szh.system.service.impl;

import com.szh.system.domain.SysThirdApiLog;
import com.szh.system.mapper.SysThirdApiLogMapper;
import com.szh.system.service.ISysThirdApiLogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 第三方接口日志
 *
 * @author admin
 */
@Service
public class SysThirdApiLogServiceImpl implements ISysThirdApiLogService {

    @Autowired
    private SysThirdApiLogMapper sysThirdApiLogMapper;

    @Override
    public void insertThirdApiLog(SysThirdApiLog log) {
        sysThirdApiLogMapper.insertThirdApiLog(log);
    }
}

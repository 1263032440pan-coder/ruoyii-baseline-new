package com.szh.system.service.impl;

import com.szh.system.domain.SysNotice;
import com.szh.system.domain.SysNoticeRead;
import com.szh.system.mapper.SysNoticeReadMapper;
import com.szh.system.service.ISysNoticeReadService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 公告已读记录 服务层实现
 *
 * @author admin
 */
@Service
public class SysNoticeReadServiceImpl implements ISysNoticeReadService {
    @Autowired
    private SysNoticeReadMapper noticeReadMapper;

    @Override
    public void markRead(Long noticeId, Long userId) {
        SysNoticeRead record = new SysNoticeRead();
        record.setNoticeId(noticeId);
        record.setUserId(userId);
        noticeReadMapper.insertNoticeRead(record);
    }

    @Override
    public int selectUnreadCount(Long userId) {
        return noticeReadMapper.selectUnreadCount(userId);
    }

    @Override
    public List<SysNotice> selectNoticeListWithReadStatus(Long userId, int limit) {
        return noticeReadMapper.selectNoticeListWithReadStatus(userId, limit);
    }

    @Override
    public void markReadBatch(Long userId, Long[] noticeIds) {
        if (noticeIds == null || noticeIds.length == 0) {
            return;
        }
        noticeReadMapper.insertNoticeReadBatch(userId, noticeIds);
    }

    @Override
    public List<Map<String, Object>> selectReadUsersByNoticeId(Long noticeId, String searchValue) {
        return noticeReadMapper.selectReadUsersByNoticeId(noticeId, searchValue);
    }

    @Override
    public void deleteByNoticeIds(Long[] noticeIds) {
        noticeReadMapper.deleteByNoticeIds(noticeIds);
    }
}

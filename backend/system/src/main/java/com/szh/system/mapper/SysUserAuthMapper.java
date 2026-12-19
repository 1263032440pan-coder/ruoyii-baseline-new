package com.szh.system.mapper;

import com.szh.system.domain.SysUserAuth;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 多渠道身份绑定 Mapper 接口
 */
public interface SysUserAuthMapper {

    SysUserAuth selectByChannelAndOpenId(
            @Param("channel") String channel,
            @Param("appKey") String appKey,
            @Param("openId") String openId);

    SysUserAuth selectByChannelAndUnionId(
            @Param("channel") String channel,
            @Param("unionId") String unionId);

    List<SysUserAuth> selectListByUserId(@Param("userId") Long userId);

    int countByUserId(@Param("userId") Long userId);

    int insertUserAuth(SysUserAuth userAuth);

    int updateUserAuthProfile(SysUserAuth userAuth);

    int deleteByUserIdAndChannel(
            @Param("userId") Long userId,
            @Param("channel") String channel,
            @Param("appKey") String appKey);
}

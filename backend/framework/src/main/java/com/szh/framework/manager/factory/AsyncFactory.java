package com.szh.framework.manager.factory;

import com.szh.common.constant.Constants;
import com.szh.common.utils.LogUtils;
import com.szh.common.utils.ServletUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.http.UserAgentUtils;
import com.szh.common.utils.ip.AddressUtils;
import com.szh.common.utils.ip.IpUtils;
import com.szh.common.utils.spring.SpringUtils;
import com.szh.system.domain.SysApiLog;
import com.szh.system.domain.SysLogininfor;
import com.szh.system.domain.SysOperLog;
import com.szh.system.domain.SysThirdApiLog;
import com.szh.system.service.ISysApiLogService;
import com.szh.system.service.ISysLogininforService;
import com.szh.system.service.ISysOperLogService;
import com.szh.system.service.ISysThirdApiLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.TimerTask;

/**
 * 异步工厂（产生任务用）
 *
 * @author admin
 */
public class AsyncFactory {
    private static final Logger sys_user_logger = LoggerFactory.getLogger("sys-user");

    /**
     * 记录登录信息
     *
     * @param username 用户名
     * @param status   状态
     * @param message  消息
     * @param args     列表
     * @return 任务task
     */
    public static TimerTask recordLogininfor(final String username, final String status, final String message,
                                             final Object... args) {
        return recordLogininforWithChannel(username, status, message, "password", args);
    }

    /**
     * 记录登录信息（含登录渠道）
     */
    public static TimerTask recordLogininforWithChannel(final String username, final String status,
                                                        final String message, final String loginChannel,
                                                        final Object... args) {
        final String userAgent = ServletUtils.getRequest() != null
                ? ServletUtils.getRequest().getHeader("User-Agent") : "";
        final String ip = IpUtils.getIpAddr();
        final String resolvedChannel = StringUtils.isNotEmpty(loginChannel) ? loginChannel : "password";
        return new TimerTask() {
            @Override
            public void run() {
                String address = AddressUtils.getRealAddressByIP(ip);
                StringBuilder s = new StringBuilder();
                s.append(LogUtils.getBlock(ip));
                s.append(address);
                s.append(LogUtils.getBlock(username));
                s.append(LogUtils.getBlock(status));
                s.append(LogUtils.getBlock(message));
                // 打印信息到日志
                sys_user_logger.info(s.toString(), args);
                // 获取客户端操作系统
                String os = UserAgentUtils.getOperatingSystem(userAgent);
                // 获取客户端浏览器
                String browser = UserAgentUtils.getBrowser(userAgent);
                // 封装对象
                SysLogininfor logininfor = new SysLogininfor();
                logininfor.setUserName(username);
                logininfor.setIpaddr(ip);
                logininfor.setLoginLocation(address);
                logininfor.setBrowser(browser);
                logininfor.setOs(os);
                logininfor.setMsg(message);
                logininfor.setLoginChannel(resolvedChannel);
                // 日志状态
                if (StringUtils.equalsAny(status, Constants.LOGIN_SUCCESS, Constants.LOGOUT, Constants.REGISTER)) {
                    logininfor.setStatus(Constants.SUCCESS);
                } else if (Constants.LOGIN_FAIL.equals(status)) {
                    logininfor.setStatus(Constants.FAIL);
                }
                // 插入数据
                SpringUtils.getBean(ISysLogininforService.class).insertLogininfor(logininfor);
            }
        };
    }

    /**
     * 操作日志记录
     *
     * @param operLog 操作日志信息
     * @return 任务task
     */
    public static TimerTask recordOper(final SysOperLog operLog) {
        return new TimerTask() {
            @Override
            public void run() {
                // 远程查询操作地点
                operLog.setOperLocation(AddressUtils.getRealAddressByIP(operLog.getOperIp()));
                SpringUtils.getBean(ISysOperLogService.class).insertOperlog(operLog);
            }
        };
    }

    /**
     * 全局接口调试日志
     *
     * @param apiLog payload
     * @return 入库任务
     */
    public static TimerTask recordSysApi(final SysApiLog apiLog) {
        return new TimerTask() {
            @Override
            public void run() {
                SpringUtils.getBean(ISysApiLogService.class).insertApiLog(apiLog);
            }
        };
    }

    /**
     * 第三方接口调试日志（由 {@link com.szh.framework.log.ThirdApiLogRecorder} 等入口触发）。
     *
     * @param log payload
     * @return 入库任务
     */
    public static TimerTask recordThirdApi(final SysThirdApiLog log) {
        return new TimerTask() {
            @Override
            public void run() {
                SpringUtils.getBean(ISysThirdApiLogService.class).insertThirdApiLog(log);
            }
        };
    }
}

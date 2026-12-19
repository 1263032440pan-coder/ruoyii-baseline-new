package com.szh.framework.log.internal;

import com.szh.common.constant.Constants;
import com.szh.common.core.text.Convert;
import com.szh.common.utils.StringUtils;
import com.szh.system.service.ISysConfigService;

/**
 * sys_config 层日志开关读取（与其它业务解耦）。
 */
public final class ApiLogConfigReader {

    private ApiLogConfigReader() {
    }

    public static boolean isSysApiLoggingEnabled(ISysConfigService cfg) {
        return readBool(cfg, Constants.SYS_CONFIG_API_LOG_ENABLED, false);
    }

    public static boolean isThirdApiLoggingEnabled(ISysConfigService cfg) {
        return readBool(cfg, Constants.SYS_CONFIG_THIRD_API_LOG_ENABLED, false);
    }

    private static boolean readBool(ISysConfigService cfg, String key, boolean emptyDefault) {
        String raw = cfg == null ? null : cfg.selectConfigByKey(key);
        if (StringUtils.isBlank(raw)) {
            return emptyDefault;
        }
        return Convert.toBool(raw.trim(), emptyDefault);
    }
}

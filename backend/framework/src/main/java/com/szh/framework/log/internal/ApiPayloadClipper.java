package com.szh.framework.log.internal;

import com.szh.common.utils.StringUtils;

/**
 * 避免 mediumtext 被极端大报文拖垮 JDBC，统一截断。
 */
public final class ApiPayloadClipper {

    public static final int DEFAULT_MAX_CHARS = 65_534;

    private ApiPayloadClipper() {
    }

    public static String clip(String text) {
        return clip(text, DEFAULT_MAX_CHARS);
    }

    public static String clip(String text, int maxChars) {
        if (text == null) {
            return null;
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return StringUtils.substring(text, 0, maxChars)
                + "\n...[truncated, length=" + text.length() + "]";
    }
}

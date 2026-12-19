package com.szh.framework.log.internal;

import org.springframework.http.MediaType;
import org.springframework.lang.Nullable;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * HTTP 内容与 JSON 的简单判定及响应体解码字符集推导。
 *
 * <p>Servlet 在未显式设置 {@code charset} 时常把编码报告为 ISO-8859-1，而 Spring MVC / Jackson 对
 * JSON 等实际写出 UTF-8 字节——若据此解码会入库乱码，故 JSON 及部分文本类型在无明确 charset 时按 UTF-8 处理。
 */
public final class ApiLogSerialization {

    private ApiLogSerialization() {
    }

    public static boolean isProbablyText(String contentType) {
        if (contentType == null || contentType.isEmpty()) {
            return true;
        }
        String c = contentType.toLowerCase();
        return c.contains("json") || c.contains("text") || c.contains("xml") || c.contains("html")
                || c.contains("csv") || c.contains("javascript");
    }

    /**
     * 从 Content-Type 与服务端报告的编码推导用于解析响应 byte[] 的 Charset。
     */
    public static Charset decodeCharsetForResponse(@Nullable String contentType, @Nullable String servletCharset) {
        if (contentType != null && !contentType.isBlank()) {
            try {
                MediaType mt = MediaType.parseMediaType(contentType);
                Charset paramCharset = mt.getCharset();
                if (paramCharset != null) {
                    return paramCharset;
                }
                String subtype = mt.getSubtype().toLowerCase();
                if (subtype.contains("json") || subtype.endsWith("+json")) {
                    return StandardCharsets.UTF_8;
                }
            } catch (IllegalArgumentException ignored) {
                // 非法 Content-Type 时走下方回退逻辑
            }
        }

        Charset declared = charsetForNameQuiet(servletCharset);
        if (declared != null && StandardCharsets.ISO_8859_1.equals(declared)) {
            String ctLow = contentType == null ? "" : contentType.toLowerCase();
            if (looksLikeUtf8DefaultFromSpring(ctLow)) {
                return StandardCharsets.UTF_8;
            }
        }
        return declared != null ? declared : StandardCharsets.UTF_8;
    }

    private static boolean looksLikeUtf8DefaultFromSpring(String ctLower) {
        if (ctLower.isEmpty()) {
            return true;
        }
        return ctLower.contains("json")
                || ctLower.startsWith("text/")
                || ctLower.contains("xml")
                || ctLower.contains("javascript")
                || ctLower.startsWith("application/");
    }

    @Nullable
    private static Charset charsetForNameQuiet(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Charset.forName(name.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}

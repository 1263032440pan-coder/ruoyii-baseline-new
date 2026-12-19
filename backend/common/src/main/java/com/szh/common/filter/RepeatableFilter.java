package com.szh.common.filter;

import com.szh.common.constant.Constants;
import com.szh.common.utils.StringUtils;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.util.Locale;

/**
 * Repeatable 过滤器：对可能被多次读取 body 的内容类型预先缓存，便于日志、防重复提交等下游使用。
 * <ul>
 *   <li>application/json（含 application/*+json）</li>
 *   <li>application/x-www-form-urlencoded</li>
 *   <li>application/xml / text/xml / text/plain 等可读文本 body</li>
 * </ul>
 * 不缓冲 multipart/form-data（可能含大文件）。
 */
public class RepeatableFilter implements Filter {
    @Override
    public void init(FilterConfig filterConfig) throws ServletException {

    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request instanceof HttpServletRequest hs && shouldBufferRequestBody(hs)) {
            RepeatedlyRequestWrapper rw = new RepeatedlyRequestWrapper(hs, response);
            hs.setAttribute(Constants.REPEATABLE_CACHED_BODY_ATTR, rw.getCachedBodyAsString());
            chain.doFilter(rw, response);
        } else {
            chain.doFilter(request, response);
        }
    }

    /**
     * 是否使用 {@link RepeatedlyRequestWrapper} 缓存请求体字节（供外层 Filter / 切面使用）。
     */
    public static boolean shouldBufferRequestBody(HttpServletRequest request) {
        String method = request.getMethod();
        if (!("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method))) {
            return false;
        }
        String rawCt = request.getContentType();
        if (StringUtils.isBlank(rawCt)) {
            return false;
        }
        String base = rawCt.split(";", 2)[0].trim();
        String baseLow = base.toLowerCase(Locale.ROOT);

        if (baseLow.startsWith(MediaType.MULTIPART_FORM_DATA_VALUE)) {
            return false;
        }
        if (StringUtils.startsWithIgnoreCase(base, MediaType.APPLICATION_JSON_VALUE)) {
            return true;
        }
        if (baseLow.contains("+json")) {
            return true;
        }
        if (StringUtils.startsWithIgnoreCase(base, MediaType.APPLICATION_FORM_URLENCODED_VALUE)) {
            return true;
        }
        if (StringUtils.startsWithIgnoreCase(base, MediaType.APPLICATION_XML_VALUE)
                || StringUtils.startsWithIgnoreCase(base, MediaType.TEXT_XML_VALUE)) {
            return true;
        }
        // 常见文本类 body（跳过 SSE）
        if (baseLow.startsWith("text/")
                && !baseLow.startsWith("text/event-stream")) {
            return true;
        }
        return false;
    }

    @Override
    public void destroy() {

    }
}

package com.szh.framework.log;

import com.alibaba.fastjson2.JSON;
import com.szh.common.constant.Constants;
import com.szh.common.core.text.Convert;
import com.szh.common.utils.ServletUtils;
import com.szh.common.utils.StringUtils;
import com.szh.common.utils.http.HttpHelper;
import com.szh.common.utils.ip.IpUtils;
import com.szh.framework.aspectj.LogAspect;
import com.szh.framework.log.internal.ApiLogConfigReader;
import com.szh.framework.log.internal.ApiLogPrincipal;
import com.szh.framework.log.internal.ApiLogSerialization;
import com.szh.framework.log.internal.ApiPayloadClipper;
import com.szh.framework.manager.AsyncManager;
import com.szh.framework.manager.factory.AsyncFactory;
import com.szh.system.domain.SysApiLog;
import com.szh.system.service.ISysConfigService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 全局 HTTP 调试日志入库（由 sys.api.log.enabled 开关；默认关闭）。
 */
public class SysApiLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SysApiLoggingFilter.class);

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private static final String[] EXCLUDE_ANT = {
            "/", "/*.html", "/*.htm", "/favicon.ico", "/profile/**",
            "/webjars/**", "/swagger-ui/**", "/swagger-resources/**",
            "/v3/api-docs", "/v3/api-docs/**", "/doc.html", "/druid/**"
    };

    private final ISysConfigService configService;

    public SysApiLoggingFilter(ISysConfigService configService) {
        this.configService = configService;
    }

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        String uri = request.getRequestURI();
        for (String p : EXCLUDE_ANT) {
            if (PATH_MATCHER.match(p, uri)) {
                return true;
            }
        }
        return matchesStaticExtension(uri);
    }

    private boolean matchesStaticExtension(String uri) {
        int i = uri.lastIndexOf('.');
        if (i < 0) {
            return false;
        }
        String ext = uri.substring(i).toLowerCase();
        return ext.equals(".js") || ext.equals(".css") || ext.equals(".map")
                || ext.equals(".woff") || ext.equals(".woff2") || ext.equals(".ttf")
                || ext.equals(".png") || ext.equals(".jpg") || ext.equals(".gif")
                || ext.equals(".ico") || ext.equals(".svg");
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        if (!ApiLogConfigReader.isSysApiLoggingEnabled(configService)) {
            chain.doFilter(request, response);
            return;
        }

        ContentCachingResponseWrapper caching = new ContentCachingResponseWrapper(response);
        long startNs = System.nanoTime();
        Throwable failure = null;
        try {
            chain.doFilter(request, caching);
        } catch (Throwable t) {
            failure = t;
            rethrowAsFilterThrowable(t);
        } finally {
            try {
                persist(request, caching, failure, startNs);
            } catch (Exception ex) {
                log.warn("sys_api_log skipped: {}", ex.getMessage());
            }
            try {
                caching.copyBodyToResponse();
            } catch (IOException ex) {
                log.debug("response copy skipped: {}", ex.getMessage());
            }
        }
    }

    /** 受 OncePerRequestFilter 签名限制：把异常重新包装为允许的声明类型 */
    private static void rethrowAsFilterThrowable(Throwable t) throws ServletException, IOException {
        if (t instanceof Error er) {
            throw er;
        }
        if (t instanceof IOException ioe) {
            throw ioe;
        }
        if (t instanceof ServletException se) {
            throw se;
        }
        if (t instanceof RuntimeException re) {
            throw re;
        }
        throw new ServletException(t);
    }

    private void persist(HttpServletRequest req, ContentCachingResponseWrapper resp, Throwable failure,
                         long startNs) {
        SysApiLog row = new SysApiLog();

        row.setHttpMethod(req.getMethod());
        row.setRequestUri(StringUtils.substring(req.getRequestURI(), 0, 512));
        row.setOperIp(IpUtils.getIpAddr());
        row.setOperName(ApiLogPrincipal.resolveUsername());

        buildAndSetRequestParam(req, row);

        int httpStatus = resp.getStatus();
        row.setHttpStatus(httpStatus);

        String contentType = resp.getContentType();
        byte[] cached = resp.getContentAsByteArray();
        row.setStatus(0);
        if (failure != null) {
            row.setStatus(1);
            row.setErrorMsg(ApiPayloadClipper.clip(
                    Convert.toStr(failure.getMessage(), failure.getClass().getName()), 2000));
        }

        if (cached != null && cached.length > 0 && ApiLogSerialization.isProbablyText(contentType)) {
            Charset charset = ApiLogSerialization.decodeCharsetForResponse(contentType, resp.getCharacterEncoding());
            row.setResponseBody(ApiPayloadClipper.clip(new String(cached, charset)));
        } else if (cached != null && cached.length > 0) {
            row.setResponseBody(ApiPayloadClipper.clip("[binary or non-text response omitted], bytes="
                    + cached.length));
        }

        row.setCostTime((System.nanoTime() - startNs) / 1_000_000L);

        AsyncManager.me().execute(AsyncFactory.recordSysApi(sanitize(row)));
    }

    /**
     * 入参合并为单列 JSON：{@code queryString}、{@code parameters}（Map）、{@code body}（字符串）。
     */
    private static void buildAndSetRequestParam(HttpServletRequest req, SysApiLog row) {
        LinkedHashMap<String, Object> snapshot = new LinkedHashMap<>();

        String qs = req.getQueryString();
        if (StringUtils.isNotBlank(qs)) {
            snapshot.put("queryString", StringUtils.substring(qs, 0, 2000));
        }

        Map<String, String> paramMap = ServletUtils.getParamMap(req);
        LinkedHashMap<String, String> parameters = maskSensitiveParamMap(paramMap);

        if (parameters.isEmpty() && StringUtils.isNotBlank(qs)) {
            parameters = maskSensitiveParamMap(parseRawQueryParams(qs));
        }
        if (!parameters.isEmpty()) {
            snapshot.put("parameters", parameters);
        }

        String bodyPiece = computeRequestBodyString(req);
        if (StringUtils.isNotEmpty(bodyPiece)) {
            snapshot.put("body", ApiPayloadClipper.clip(bodyPiece));
        }

        if (snapshot.isEmpty()) {
            return;
        }
        row.setRequestParam(ApiPayloadClipper.clip(JSON.toJSONString(snapshot)));
    }

    private static String computeRequestBodyString(HttpServletRequest req) {
        String ct = req.getContentType();
        String ctLow = ct == null ? "" : ct.toLowerCase(Locale.ROOT);
        if (ctLow.startsWith(MediaType.MULTIPART_FORM_DATA_VALUE)) {
            return buildMultipartRequestSummary(req);
        }
        if ("GET".equalsIgnoreCase(req.getMethod()) || "HEAD".equalsIgnoreCase(req.getMethod())) {
            return "";
        }
        String cachedBody = Convert.toStr(req.getAttribute(Constants.REPEATABLE_CACHED_BODY_ATTR), "");
        if (StringUtils.isNotEmpty(cachedBody)) {
            return cachedBody;
        }
        try {
            return HttpHelper.getBodyString(req);
        } catch (Exception e) {
            return "[body read omitted] " + e.getClass().getSimpleName();
        }
    }

    private static Map<String, String> parseRawQueryParams(String qs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String seg : qs.split("&")) {
            if (StringUtils.isBlank(seg)) {
                continue;
            }
            int eq = seg.indexOf('=');
            String k = eq >= 0 ? seg.substring(0, eq) : seg;
            String v = eq >= 0 ? seg.substring(eq + 1) : "";
            Charset utf8 = StandardCharsets.UTF_8;
            try {
                k = URLDecoder.decode(k, utf8);
                v = URLDecoder.decode(v, utf8);
            } catch (IllegalArgumentException ignored) {
            }
            out.merge(k, v, (a, b) -> a + "," + b);
        }
        return out;
    }

    private static String buildMultipartRequestSummary(HttpServletRequest req) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("[multipart/form-data] ");
        try {
            for (Part part : req.getParts()) {
                String name = part.getName();
                String filename = part.getSubmittedFileName();
                if (StringUtils.isNotEmpty(filename)) {
                    sb.append(name != null ? name : "file")
                            .append("=<file:").append(filename).append(", ")
                            .append(part.getSize()).append(" bytes>; ");
                } else {
                    final int cap = 4096;
                    long declared = part.getSize();
                    int toRead = declared > 0 ? (int) Math.min(declared, cap) : cap;
                    try (InputStream in = part.getInputStream()) {
                        byte[] buf = in.readNBytes(toRead);
                        String text = new String(buf, StandardCharsets.UTF_8);
                        if (shouldMaskParam(name != null ? name : "")) {
                            text = "***";
                        }
                        sb.append(name != null ? name : "?").append("=").append(text);
                        if (declared > buf.length || (declared <= 0 && buf.length >= cap)) {
                            sb.append("...[truncated]");
                        }
                        sb.append("; ");
                    }
                }
            }
        } catch (Exception e) {
            sb.append("(无法读取 part：").append(e.getClass().getSimpleName()).append(")");
        }
        return sb.toString();
    }

    private static SysApiLog sanitize(SysApiLog row) {
        row.setOperName(StringUtils.substring(Convert.toStr(row.getOperName(), ""), 0, 64));
        if (StringUtils.isNotEmpty(row.getRequestParam())) {
            row.setRequestParam(ApiPayloadClipper.clip(row.getRequestParam()));
        }
        if (row.getStatus() == null) {
            row.setStatus(0);
        }
        if (row.getHttpStatus() == null) {
            row.setHttpStatus(0);
        }
        return row;
    }

    private static LinkedHashMap<String, String> maskSensitiveParamMap(Map<String, String> raw) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String rk = e.getKey();
            if (rk == null) {
                continue;
            }
            String val = e.getValue();
            if (shouldMaskParam(rk)) {
                out.put(rk, "***");
            } else {
                out.put(rk, val);
            }
        }
        return out;
    }

    private static boolean shouldMaskParam(String rk) {
        String low = rk.toLowerCase(Locale.ROOT);
        if (low.contains("password")) {
            return true;
        }
        for (String ex : LogAspect.EXCLUDE_PROPERTIES) {
            if (ex != null && rk.equalsIgnoreCase(ex)) {
                return true;
            }
        }
        return false;
    }
}

package com.xzmobile.platform.multiauth.http;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Aspect 4 HTTP client interceptor that buffers response bodies for safe downstream reading,
 * masks sensitive credentials in URLs/bodies, logs audit traces via SLF4J, and publishes
 * {@link MultiAuthOutboundHttpEvent}.
 */
public class OutboundAuditClientInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(OutboundAuditClientInterceptor.class);

    private static final ThreadLocal<String> CHANNEL_HOLDER = new ThreadLocal<>();

    private final ApplicationEventPublisher eventPublisher;

    public OutboundAuditClientInterceptor(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = Objects.requireNonNull(eventPublisher, "eventPublisher must not be null");
    }

    static void setCurrentChannel(String channel) {
        if (channel == null) {
            CHANNEL_HOLDER.remove();
        } else {
            CHANNEL_HOLDER.set(channel);
        }
    }

    static void clearCurrentChannel() {
        CHANNEL_HOLDER.remove();
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution) throws IOException {
        long startNanos = System.nanoTime();
        String channel = CHANNEL_HOLDER.get();
        String method = request.getMethod() != null ? request.getMethod().name() : "UNKNOWN";
        String maskedUrl = SensitiveDataMasker.maskUrl(request.getURI());
        String maskedRequestBody = SensitiveDataMasker.maskBody(
                body != null && body.length > 0 ? new String(body, StandardCharsets.UTF_8) : "");

        Integer statusCode = null;
        String maskedResponseBody = "";
        String errorMessage = null;
        try {
            ClientHttpResponse rawResponse = execution.execute(request, body);
            byte[] responseBytes = StreamUtils.copyToByteArray(rawResponse.getBody());
            BufferingClientHttpResponse bufferedResponse = new BufferingClientHttpResponse(rawResponse, responseBytes);
            statusCode = rawResponse.getStatusCode().value();
            maskedResponseBody = SensitiveDataMasker.maskBody(new String(responseBytes, StandardCharsets.UTF_8));
            return bufferedResponse;
        } catch (IOException | RuntimeException ex) {
            errorMessage = ex.getMessage();
            throw ex;
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (errorMessage == null) {
                log.debug("multi-auth outbound http channel={} method={} url={} status={} durationMs={}",
                        channel, method, maskedUrl, statusCode, durationMs);
            } else {
                log.warn("multi-auth outbound http failed channel={} method={} url={} durationMs={} error={}",
                        channel, method, maskedUrl, durationMs, SensitiveDataMasker.maskBody(errorMessage));
            }
            try {
                eventPublisher.publishEvent(new MultiAuthOutboundHttpEvent(
                        this,
                        channel,
                        method,
                        maskedUrl,
                        statusCode,
                        maskedRequestBody,
                        maskedResponseBody,
                        durationMs,
                        errorMessage != null ? SensitiveDataMasker.maskBody(errorMessage) : null));
            } catch (Exception ex) {
                log.warn("multi-auth outbound audit event listener failed channel={} method={} url={} error={}",
                        channel, method, maskedUrl, SensitiveDataMasker.maskBody(ex.getMessage()), ex);
            }
        }
    }

    private static final class BufferingClientHttpResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;
        private final byte[] body;

        private BufferingClientHttpResponse(ClientHttpResponse delegate, byte[] body) {
            this.delegate = delegate;
            this.body = body != null ? body : new byte[0];
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public void close() {
            delegate.close();
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }
    }
}

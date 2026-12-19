package com.xzmobile.platform.multiauth.http;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Encapsulated outbound HTTP client for multi-auth channel adapters.
 * Keeps its {@link RestClient} private so no generic {@code RestClient} bean is exposed to host contexts.
 */
public class MultiAuthHttpExecutor {

    private final RestClient restClient;

    public MultiAuthHttpExecutor(
            OutboundAuditClientInterceptor auditInterceptor,
            MultiAuthProperties properties) {
        Objects.requireNonNull(auditInterceptor, "auditInterceptor must not be null");
        Objects.requireNonNull(properties, "properties must not be null");
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Math.max(100, properties.getHttp().getConnectTimeoutMs()));
        requestFactory.setReadTimeout(Math.max(100, properties.getHttp().getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(auditInterceptor)
                .build();
    }

    /**
     * Constructor accepting a caller-supplied {@link RestClient.Builder} (e.g. for {@code MockRestServiceServer} tests).
     */
    public MultiAuthHttpExecutor(
            RestClient.Builder builder,
            OutboundAuditClientInterceptor auditInterceptor) {
        Objects.requireNonNull(builder, "builder must not be null");
        Objects.requireNonNull(auditInterceptor, "auditInterceptor must not be null");
        this.restClient = builder
                .requestInterceptor(auditInterceptor)
                .build();
    }

    public String getForString(String channel, String url) {
        return execute(channel, client -> client.get().uri(url).retrieve().body(String.class));
    }

    public <T> T getForObject(String channel, String url, Class<T> responseType) {
        return execute(channel, client -> client.get().uri(url).retrieve().body(responseType));
    }

    public String postJsonForString(String channel, String url, Object body, Map<String, String> headers) {
        return execute(channel, client -> {
            RestClient.RequestBodySpec spec = client.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON);
            if (headers != null) {
                headers.forEach(spec::header);
            }
            if (body != null) {
                spec.body(body);
            }
            return spec.retrieve().body(String.class);
        });
    }

    public <T> T execute(String channel, Function<RestClient, T> action) {
        Objects.requireNonNull(action, "action must not be null");
        OutboundAuditClientInterceptor.setCurrentChannel(channel);
        try {
            return action.apply(restClient);
        } finally {
            OutboundAuditClientInterceptor.clearCurrentChannel();
        }
    }
}

package com.xzmobile.platform.multiauth.channel.sms;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Unified {@link SmsSender} implementation that routes each {@code appKey} to the configured
 * native {@link SmsSenderStrategy} ({@code cmcc-mas}, {@code aliyun}, {@code http}) or {@code mock}.
 */
public class RoutingSmsSender implements SmsSender {

    private static final String DEFAULT_APP_KEY = "default";
    private static final String MOCK_PROVIDER = "mock";

    private final MultiAuthProperties properties;
    private final List<SmsSenderStrategy> strategies;
    private final MockSmsSender mockSmsSender;

    public RoutingSmsSender(
            MultiAuthProperties properties,
            List<SmsSenderStrategy> strategies) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.strategies = strategies != null ? List.copyOf(strategies) : List.of();
        this.mockSmsSender = new MockSmsSender(properties);
    }

    @Override
    public void send(String appKey, String phone, String code, String scene) {
        String resolvedAppKey = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        String provider = resolveProvider(resolvedAppKey);
        if (MOCK_PROVIDER.equalsIgnoreCase(provider)) {
            mockSmsSender.send(resolvedAppKey, phone, code, scene);
            return;
        }
        for (SmsSenderStrategy strategy : strategies) {
            if (strategy.supports(provider)) {
                strategy.send(resolvedAppKey, phone, code, scene);
                return;
            }
        }
        throw new MultiAuthException(
                AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                "Unsupported SMS provider [" + provider + "]");
    }

    public String resolveProvider(String appKey) {
        MultiAuthProperties.SmsProperties smsProps = properties.getChannels().getSms();
        Map<String, MultiAuthProperties.SmsChannelProperties> apps = smsProps.getApps();
        MultiAuthProperties.SmsChannelProperties appProps = apps != null ? apps.get(appKey) : null;

        if (appProps != null) {
            if (StringUtils.hasText(appProps.getProvider())) {
                return appProps.getProvider().trim();
            }
            if (appProps.getHttp() != null && appProps.getHttp().isEnabled()) {
                return HttpTemplateSmsSender.PROVIDER;
            }
        }
        if (StringUtils.hasText(smsProps.getProvider())) {
            return smsProps.getProvider().trim();
        }
        if (smsProps.getHttp() != null && smsProps.getHttp().isEnabled()) {
            return HttpTemplateSmsSender.PROVIDER;
        }
        if (smsProps.isMockEnabled()) {
            return MOCK_PROVIDER;
        }
        throw new MultiAuthException(
                AuthErrorCode.CHANNEL_DISABLED,
                "No SMS provider configured for appKey [" + appKey + "]");
    }
}

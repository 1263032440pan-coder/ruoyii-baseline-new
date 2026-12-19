package com.xzmobile.platform.multiauth.channel.sms;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Objects;

/**
 * Development-only SLF4J-backed {@link SmsSender} activated when
 * {@code multi-auth.channels.sms.mock-enabled=true} and no host {@link SmsSender} bean is present.
 */
public class MockSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(MockSmsSender.class);

    private final MultiAuthProperties properties;

    public MockSmsSender(MultiAuthProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public void send(String appKey, String phone, String code, String scene) {
        MultiAuthProperties.SmsProperties smsProps = properties.getChannels().getSms();
        Map<String, MultiAuthProperties.SmsChannelProperties> apps = smsProps.getApps();
        MultiAuthProperties.SmsChannelProperties appProps = apps != null ? apps.get(appKey) : null;

        String signName = appProps != null && StringUtils.hasText(appProps.getSignName())
                ? appProps.getSignName()
                : smsProps.getSignName();
        String templateCode = appProps != null && StringUtils.hasText(appProps.getTemplateCode())
                ? appProps.getTemplateCode()
                : smsProps.getTemplateCode();

        log.info(
                "[MultiAuth MockSMS] appKey={}, scene={}, phone={}, signName={}, templateCode={}, code={}",
                appKey,
                scene,
                maskPhone(phone),
                signName,
                templateCode,
                code);
    }

    private String maskPhone(String phone) {
        if (!StringUtils.hasText(phone) || phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}

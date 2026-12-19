package com.xzmobile.platform.multiauth.channel.sms;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AbstractChallengeChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.spi.SmsSender;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * SMS OTP challenge adapter backed by {@link AbstractChallengeChannelAdapter} and host {@link SmsSender}.
 */
public class SmsAuthAdapter extends AbstractChallengeChannelAdapter {

    public static final String CHANNEL = "sms";

    private static final Pattern CN_MOBILE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern E164_PHONE_PATTERN = Pattern.compile("^\\+[1-9]\\d{6,14}$");

    private final SmsSender smsSender;

    public SmsAuthAdapter(
            AuthStateStore stateStore,
            SmsSender smsSender,
            MultiAuthProperties properties) {
        super(stateStore, properties);
        this.smsSender = Objects.requireNonNull(smsSender, "smsSender must not be null");
    }

    @Override
    public String channel() {
        return CHANNEL;
    }

    @Override
    public boolean supportsAppKey(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.SmsChannelProperties> apps = properties.getChannels().getSms().getApps();
        if (apps == null || apps.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return apps.containsKey(resolved) || DEFAULT_APP_KEY.equals(resolved);
    }

    @Override
    public boolean isEnabled(String appKey) {
        MultiAuthProperties.SmsProperties sms = properties.getChannels().getSms();
        if (!sms.isEnabled()) {
            return false;
        }
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.SmsChannelProperties> apps = sms.getApps();
        if (apps == null || apps.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        MultiAuthProperties.SmsChannelProperties cfg = apps.get(resolved);
        if (cfg == null) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return cfg.isEnabled();
    }

    @Override
    protected String normalizeAndValidateTarget(String rawTarget) {
        String normalized = super.normalizeAndValidateTarget(rawTarget);
        if (!CN_MOBILE_PATTERN.matcher(normalized).matches()
                && !E164_PHONE_PATTERN.matcher(normalized).matches()) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid phone number format");
        }
        return normalized;
    }

    @Override
    protected void doSendChallenge(
            String appKey,
            String target,
            String code,
            String scene,
            AuthContext context) {
        try {
            smsSender.send(appKey, target, code, scene);
        } catch (MultiAuthException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new MultiAuthException(AuthErrorCode.THIRD_PARTY_API_ERROR, "Failed to send SMS verification code", ex);
        }
    }

    @Override
    protected AuthIdentity buildIdentity(
            String appKey,
            String target,
            AuthLoginRequest request,
            AuthContext context) {
        return AuthIdentity.builder()
                .channel(CHANNEL)
                .appKey(appKey)
                .principalId(target)
                .phone(target)
                .build();
    }
}

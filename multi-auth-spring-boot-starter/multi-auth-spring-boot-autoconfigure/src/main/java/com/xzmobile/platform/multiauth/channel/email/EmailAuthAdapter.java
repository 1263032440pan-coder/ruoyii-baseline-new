package com.xzmobile.platform.multiauth.channel.email;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AbstractChallengeChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Email OTP challenge adapter backed by {@link AbstractChallengeChannelAdapter}
 * and Spring Framework's {@link JavaMailSender}.
 */
public class EmailAuthAdapter extends AbstractChallengeChannelAdapter {

    public static final String CHANNEL = "email";

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private final JavaMailSender javaMailSender;

    public EmailAuthAdapter(
            AuthStateStore stateStore,
            JavaMailSender javaMailSender,
            MultiAuthProperties properties) {
        super(stateStore, properties);
        this.javaMailSender = Objects.requireNonNull(javaMailSender, "javaMailSender must not be null");
    }

    @Override
    public String channel() {
        return CHANNEL;
    }

    @Override
    public boolean supportsAppKey(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.EmailChannelProperties> apps = properties.getChannels().getEmail().getApps();
        if (apps == null || apps.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return apps.containsKey(resolved) || DEFAULT_APP_KEY.equals(resolved);
    }

    @Override
    public boolean isEnabled(String appKey) {
        MultiAuthProperties.EmailProperties email = properties.getChannels().getEmail();
        if (!email.isEnabled()) {
            return false;
        }
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.EmailChannelProperties> apps = email.getApps();
        if (apps == null || apps.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        MultiAuthProperties.EmailChannelProperties cfg = apps.get(resolved);
        if (cfg == null) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return cfg.isEnabled();
    }

    @Override
    protected String normalizeAndValidateTarget(String rawTarget) {
        String normalized = super.normalizeAndValidateTarget(rawTarget).toLowerCase(Locale.ROOT);
        if (!EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Invalid email address format");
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
        MultiAuthProperties.EmailProperties emailProps = properties.getChannels().getEmail();
        Map<String, MultiAuthProperties.EmailChannelProperties> apps = emailProps.getApps();
        MultiAuthProperties.EmailChannelProperties appProps = apps != null ? apps.get(appKey) : null;

        String from = firstNonBlank(appProps != null ? appProps.getFrom() : null, emailProps.getFrom(), null);
        String subject = firstNonBlank(appProps != null ? appProps.getSubject() : null, emailProps.getSubject(), "登录验证码");
        String template = firstNonBlank(
                appProps != null ? appProps.getContentTemplate() : null,
                emailProps.getContentTemplate(),
                "您的登录验证码是：{code}，{ttlMinutes} 分钟内有效。如非本人操作请忽略。");

        long ttlMinutes = Math.max(1L, (properties.getSecurity().getCodeTtlSeconds() + 59L) / 60L);
        String content = template
                .replace("{code}", code)
                .replace("{ttlMinutes}", String.valueOf(ttlMinutes))
                .replace("{scene}", scene);

        SimpleMailMessage message = new SimpleMailMessage();
        if (StringUtils.hasText(from)) {
            message.setFrom(from);
        }
        message.setTo(target);
        message.setSubject(subject);
        message.setText(content);

        try {
            javaMailSender.send(message);
        } catch (MailException ex) {
            throw new MultiAuthException(AuthErrorCode.THIRD_PARTY_API_ERROR, "Failed to send email verification code", ex);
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
                .email(target)
                .build();
    }

    private String firstNonBlank(String primary, String secondary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary;
        }
        if (StringUtils.hasText(secondary)) {
            return secondary;
        }
        return fallback;
    }
}

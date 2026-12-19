package com.xzmobile.platform.multiauth.channel.password;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Objects;

/**
 * Built-in username/password authentication adapter delegating credential verification
 * to host-provided {@link PasswordAuthenticator}.
 */
public class PasswordAuthAdapter implements AuthChannelAdapter {

    public static final String CHANNEL = "password";

    private final PasswordAuthenticator<?> passwordAuthenticator;
    private final MultiAuthProperties properties;

    public PasswordAuthAdapter(
            PasswordAuthenticator<?> passwordAuthenticator,
            MultiAuthProperties properties) {
        this.passwordAuthenticator = Objects.requireNonNull(
                passwordAuthenticator, "passwordAuthenticator must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public String channel() {
        return CHANNEL;
    }

    @Override
    public boolean supportsAppKey(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.PasswordChannelProperties> map = properties.getChannels().getPassword();
        if (map == null || map.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return map.containsKey(resolved) || DEFAULT_APP_KEY.equals(resolved);
    }

    @Override
    public boolean isEnabled(String appKey) {
        String resolved = StringUtils.hasText(appKey) ? appKey.trim() : DEFAULT_APP_KEY;
        Map<String, MultiAuthProperties.PasswordChannelProperties> map = properties.getChannels().getPassword();
        if (map == null || map.isEmpty()) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        MultiAuthProperties.PasswordChannelProperties cfg = map.get(resolved);
        if (cfg == null) {
            return DEFAULT_APP_KEY.equals(resolved);
        }
        return cfg.isEnabled();
    }

    @Override
    public AuthIdentity authenticate(AuthLoginRequest request, AuthContext context) {
        if (request == null || !StringUtils.hasText(request.getPrincipal()) || !StringUtils.hasText(request.getCredential())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Username and password must not be empty");
        }
        String username = request.getPrincipal().trim();
        AuthContext safeContext = context != null ? context : AuthContext.empty();
        Object user = passwordAuthenticator.authenticate(username, request.getCredential(), safeContext);
        if (user == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Invalid username or password");
        }
        safeContext.putAttribute(AuthContext.ATTR_AUTHENTICATED_USER, user);
        return AuthIdentity.builder()
                .channel(CHANNEL)
                .appKey(request.resolvedAppKey())
                .principalId(username)
                .username(username)
                .build();
    }

    @Override
    public AuthIdentity prepareForRegister(AuthRegisterPayload payload, AuthContext context) {
        if (payload == null || !StringUtils.hasText(payload.getPrincipal()) || !StringUtils.hasText(payload.getCredential())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Username and password are required for registration");
        }
        String username = payload.getPrincipal().trim();
        AuthContext safeContext = context != null ? context : AuthContext.empty();
        passwordAuthenticator.validateForRegister(username, payload.getCredential(), safeContext);
        return AuthIdentity.builder()
                .channel(CHANNEL)
                .appKey(payload.resolvedAppKey())
                .principalId(username)
                .username(username)
                .nickname(payload.getNickname())
                .avatar(payload.getAvatar())
                .build();
    }
}

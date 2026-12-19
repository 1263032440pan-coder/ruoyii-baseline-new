package com.xzmobile.platform.multiauth.core;

import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Strategy registry mapping channel identifiers to {@link AuthChannelAdapter} instances
 * with zero hardcoded channel branching.
 */
public class AuthChannelRegistry {

    private final Map<String, AuthChannelAdapter> adapters;

    public AuthChannelRegistry(List<AuthChannelAdapter> adapterList) {
        Map<String, AuthChannelAdapter> map = new LinkedHashMap<>();
        if (adapterList != null) {
            for (AuthChannelAdapter adapter : adapterList) {
                if (adapter != null && StringUtils.hasText(adapter.channel())) {
                    String key = normalizeChannel(adapter.channel());
                    if (map.containsKey(key)) {
                        throw new IllegalStateException("Duplicate AuthChannelAdapter for channel: " + key);
                    }
                    map.put(key, adapter);
                }
            }
        }
        this.adapters = Collections.unmodifiableMap(map);
    }

    public AuthChannelAdapter getRequiredAdapter(String channel, String appKey) {
        if (!StringUtils.hasText(channel)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Channel must not be empty");
        }
        String normalizedChannel = normalizeChannel(channel);
        AuthChannelAdapter adapter = adapters.get(normalizedChannel);
        if (adapter == null) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported authentication channel: " + normalizedChannel);
        }
        String resolvedAppKey = StringUtils.hasText(appKey)
                ? appKey.trim()
                : AuthChannelAdapter.DEFAULT_APP_KEY;
        if (!adapter.isEnabled(resolvedAppKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_DISABLED,
                    "Authentication channel [" + normalizedChannel + ":" + resolvedAppKey + "] is disabled");
        }
        if (!adapter.supportsAppKey(resolvedAppKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported appKey [" + resolvedAppKey + "] for channel [" + normalizedChannel + "]");
        }
        return adapter;
    }

    public Optional<AuthChannelAdapter> findAdapter(String channel) {
        if (!StringUtils.hasText(channel)) {
            return Optional.empty();
        }
        return Optional.ofNullable(adapters.get(normalizeChannel(channel)));
    }

    public Set<String> registeredChannels() {
        return adapters.keySet();
    }

    private static String normalizeChannel(String channel) {
        return channel.trim().toLowerCase(Locale.ROOT);
    }
}

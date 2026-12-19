package com.xzmobile.platform.multiauth.testhost;

import com.xzmobile.platform.multiauth.channel.password.PasswordAuthAdapter;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure in-memory {@link AuthUserResolver} implementation with zero database or ORM dependencies.
 */
public class InMemoryUserResolver implements AuthUserResolver<TestUser> {

    private final AtomicLong idSequence = new AtomicLong(1);
    private final AtomicInteger registerInvocationCount = new AtomicInteger(0);
    private final Map<String, TestUser> usersById = new ConcurrentHashMap<>();
    private final Map<String, String> bindingToUserId = new ConcurrentHashMap<>();

    @Override
    public Optional<TestUser> findUser(AuthIdentity identity, AuthContext context) {
        String key = bindingKey(identity);
        String userId = bindingToUserId.get(key);
        return userId == null ? Optional.empty() : Optional.ofNullable(usersById.get(userId));
    }

    public Optional<TestUser> findByUsername(String appKey, String username) {
        if (!StringUtils.hasText(username)) {
            return Optional.empty();
        }
        String resolvedAppKey = StringUtils.hasText(appKey) ? appKey.trim() : "default";
        String key = PasswordAuthAdapter.CHANNEL + ":" + resolvedAppKey + ":" + username.trim();
        String userId = bindingToUserId.get(key);
        return userId == null ? Optional.empty() : Optional.ofNullable(usersById.get(userId));
    }

    @Override
    public TestUser registerUser(AuthIdentity identity, AuthRegisterPayload payload, AuthContext context) {
        registerInvocationCount.incrementAndGet();
        String key = bindingKey(identity);
        String existingUserId = bindingToUserId.get(key);
        if (existingUserId != null) {
            return usersById.get(existingUserId);
        }
        String userId = "u_" + idSequence.getAndIncrement();
        String username = StringUtils.hasText(identity.getUsername())
                ? identity.getUsername()
                : identity.getPrincipalId();
        String nickname = payload != null && StringUtils.hasText(payload.getNickname())
                ? payload.getNickname()
                : identity.getNickname();
        TestUser user = new TestUser(userId, username, nickname);
        if (PasswordAuthAdapter.CHANNEL.equals(identity.getChannel())
                && payload != null && StringUtils.hasText(payload.getCredential())) {
            user.setPassword(payload.getCredential());
        }
        user.setPhone(identity.getPhone());
        user.setEmail(identity.getEmail());
        user.setAvatar(payload != null && StringUtils.hasText(payload.getAvatar())
                ? payload.getAvatar()
                : identity.getAvatar());
        if (payload != null && payload.getProfile() != null) {
            user.getProfile().putAll(payload.getProfile());
        }
        user.getBoundBindings().add(key);
        usersById.put(userId, user);
        bindingToUserId.put(key, userId);
        return user;
    }

    public void linkIdentity(TestUser user, AuthIdentity identity) {
        if (user == null || identity == null) {
            return;
        }
        String key = bindingKey(identity);
        bindingToUserId.put(key, user.getUserId());
        user.getBoundBindings().add(key);
        usersById.put(user.getUserId(), user);
    }

    public void unlinkChannel(TestUser user, String channel, String appKey) {
        if (user == null || !StringUtils.hasText(channel)) {
            return;
        }
        String resolvedAppKey = StringUtils.hasText(appKey) ? appKey.trim() : "default";
        String prefix = channel.trim().toLowerCase() + ":" + resolvedAppKey + ":";
        user.getBoundBindings().removeIf(key -> {
            if (key.startsWith(prefix)) {
                bindingToUserId.remove(key, user.getUserId());
                return true;
            }
            return false;
        });
    }

    public Optional<TestUser> findById(String userId) {
        return userId == null ? Optional.empty() : Optional.ofNullable(usersById.get(userId));
    }

    @Override
    public TestUser bindUser(AuthIdentity identity, AuthBindPayload payload, AuthContext context) {
        if (payload == null || !StringUtils.hasText(payload.getPrincipal())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Bind target principal is required");
        }
        String bindChannel = StringUtils.hasText(payload.getBindChannel())
                ? payload.getBindChannel()
                : PasswordAuthAdapter.CHANNEL;
        String bindAppKey = payload.resolvedBindAppKey();
        String targetKey = bindChannel + ":" + bindAppKey + ":" + payload.getPrincipal().trim();
        String userId = bindingToUserId.get(targetKey);
        if (userId == null || !usersById.containsKey(userId)) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Target host user not found");
        }
        TestUser user = usersById.get(userId);
        String newKey = bindingKey(identity);
        bindingToUserId.put(newKey, userId);
        user.getBoundBindings().add(newKey);
        return user;
    }

    public int userCount() {
        return usersById.size();
    }

    public int registerInvocationCount() {
        return registerInvocationCount.get();
    }

    public void clear() {
        usersById.clear();
        bindingToUserId.clear();
        idSequence.set(1);
        registerInvocationCount.set(0);
    }

    private static String bindingKey(AuthIdentity identity) {
        String appKey = StringUtils.hasText(identity.getAppKey()) ? identity.getAppKey() : "default";
        return identity.getChannel() + ":" + appKey + ":" + identity.getPrincipalId();
    }
}

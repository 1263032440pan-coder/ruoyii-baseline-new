package com.xzmobile.platform.multiauth.state;

import com.xzmobile.platform.multiauth.model.AuthIdentity;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe in-memory {@link AuthStateStore} fallback for lightweight unit tests
 * and environments without Redis.
 */
public class InMemoryAuthStateStore implements AuthStateStore {

    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private final Map<String, ChallengeEntry> challenges = new ConcurrentHashMap<>();
    private final Map<String, ExpiringValue<OAuthStatePayload>> oauthStates = new ConcurrentHashMap<>();
    private final Map<String, ExpiringValue<AuthIdentity>> pendingIdentities = new ConcurrentHashMap<>();
    private final Map<String, Long> nonces = new ConcurrentHashMap<>();
    private final Map<String, ExpiringValue<String>> registerLocks = new ConcurrentHashMap<>();
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<String, ExpiringCounter> dailyCounters = new ConcurrentHashMap<>();

    @Override
    public void saveChallengeCode(String channel, String scene, String target, String code, Duration ttl) {
        long expiresAt = toExpiresAt(ttl);
        String key = challengeKey(channel, scene, target);
        challenges.put(key, new ChallengeEntry(code, expiresAt));
    }

    @Override
    public ChallengeVerifyResult verifyAndConsumeChallengeCode(
            String channel,
            String scene,
            String target,
            String inputCode,
            int maxAttempts) {
        String key = challengeKey(channel, scene, target);
        ChallengeEntry entry = challenges.get(key);
        if (entry == null) {
            return ChallengeVerifyResult.EXPIRED;
        }
        synchronized (entry) {
            if (challenges.get(key) != entry || isExpired(entry.expiresAt)) {
                challenges.remove(key, entry);
                return ChallengeVerifyResult.EXPIRED;
            }
            if (entry.code != null && entry.code.equals(inputCode)) {
                challenges.remove(key, entry);
                return ChallengeVerifyResult.OK;
            }
            int attempts = entry.attempts.incrementAndGet();
            int effectiveMax = Math.max(1, maxAttempts);
            if (attempts >= effectiveMax) {
                challenges.remove(key, entry);
                return ChallengeVerifyResult.ATTEMPTS_EXCEEDED;
            }
            return ChallengeVerifyResult.MISMATCH;
        }
    }

    @Override
    public void saveOAuthState(String state, OAuthStatePayload payload, Duration ttl) {
        oauthStates.put(state, new ExpiringValue<>(payload, toExpiresAt(ttl)));
    }

    @Override
    public Optional<OAuthStatePayload> consumeOAuthState(String state) {
        if (!StringUtils.hasText(state)) {
            return Optional.empty();
        }
        ExpiringValue<OAuthStatePayload> removed = oauthStates.remove(state);
        if (removed == null || isExpired(removed.expiresAt)) {
            return Optional.empty();
        }
        return Optional.ofNullable(removed.value);
    }

    @Override
    public void savePendingIdentity(String pendingToken, AuthIdentity identity, Duration ttl) {
        pendingIdentities.put(pendingToken, new ExpiringValue<>(identity, toExpiresAt(ttl)));
    }

    @Override
    public Optional<AuthIdentity> consumePendingIdentity(String pendingToken) {
        if (!StringUtils.hasText(pendingToken)) {
            return Optional.empty();
        }
        ExpiringValue<AuthIdentity> removed = pendingIdentities.remove(pendingToken);
        if (removed == null || isExpired(removed.expiresAt)) {
            return Optional.empty();
        }
        return Optional.ofNullable(removed.value);
    }

    @Override
    public boolean markNonceIfAbsent(String nonce, Duration ttl) {
        if (!StringUtils.hasText(nonce)) {
            return false;
        }
        long now = System.currentTimeMillis();
        long expiresAt = now + Math.max(1L, ttl.toMillis());
        final boolean[] marked = {false};
        nonces.compute(nonce, (k, existingExpiresAt) -> {
            if (existingExpiresAt == null || existingExpiresAt <= now) {
                marked[0] = true;
                return expiresAt;
            }
            marked[0] = false;
            return existingExpiresAt;
        });
        return marked[0];
    }

    @Override
    public Optional<String> tryAcquireRegisterLock(String channel, String principalId, Duration ttl) {
        String key = lockKey(channel, principalId);
        long now = System.currentTimeMillis();
        long expiresAt = now + Math.max(1L, ttl.toMillis());
        String token = UUID.randomUUID().toString();
        final boolean[] acquired = {false};
        registerLocks.compute(key, (k, existing) -> {
            if (existing == null || existing.expiresAt <= now) {
                acquired[0] = true;
                return new ExpiringValue<>(token, expiresAt);
            }
            acquired[0] = false;
            return existing;
        });
        return acquired[0] ? Optional.of(token) : Optional.empty();
    }

    @Override
    public void releaseRegisterLock(String channel, String principalId, String lockToken) {
        if (!StringUtils.hasText(lockToken)) {
            return;
        }
        String key = lockKey(channel, principalId);
        registerLocks.computeIfPresent(key, (k, existing) ->
                lockToken.equals(existing.value) ? null : existing);
    }

    @Override
    public synchronized RateLimitResult checkAndRecordRateLimit(
            String channel,
            String target,
            String clientIp,
            Duration cooldown,
            int dailyLimitPerTarget,
            int dailyLimitPerIp) {
        long now = System.currentTimeMillis();
        String day = LocalDate.now().format(DAY_FORMATTER);
        String cooldownKey = channel + ":" + target;
        Long cooldownUntil = cooldowns.get(cooldownKey);
        if (cooldown != null && !cooldown.isZero() && !cooldown.isNegative()
                && cooldownUntil != null && cooldownUntil > now) {
            return RateLimitResult.COOLDOWN;
        }

        String targetCounterKey = "target:" + channel + ":" + target + ":" + day;
        ExpiringCounter targetCounter = getActiveCounter(targetCounterKey, now);
        if (dailyLimitPerTarget > 0 && targetCounter != null && targetCounter.count.get() >= dailyLimitPerTarget) {
            return RateLimitResult.DAILY_TARGET_EXCEEDED;
        }

        String ipCounterKey = StringUtils.hasText(clientIp) ? ("ip:" + clientIp + ":" + day) : null;
        ExpiringCounter ipCounter = ipCounterKey != null ? getActiveCounter(ipCounterKey, now) : null;
        if (ipCounterKey != null && dailyLimitPerIp > 0 && ipCounter != null && ipCounter.count.get() >= dailyLimitPerIp) {
            return RateLimitResult.IP_LIMIT_EXCEEDED;
        }

        if (cooldown != null && !cooldown.isZero() && !cooldown.isNegative()) {
            cooldowns.put(cooldownKey, now + cooldown.toMillis());
        }
        long endOfDay = now + Duration.ofDays(1).toMillis();
        if (dailyLimitPerTarget > 0) {
            incrementCounter(targetCounterKey, targetCounter, endOfDay);
        }
        if (ipCounterKey != null && dailyLimitPerIp > 0) {
            incrementCounter(ipCounterKey, ipCounter, endOfDay);
        }
        return RateLimitResult.ALLOWED;
    }

    private ExpiringCounter getActiveCounter(String key, long now) {
        ExpiringCounter counter = dailyCounters.get(key);
        if (counter != null && counter.expiresAt <= now) {
            dailyCounters.remove(key, counter);
            return null;
        }
        return counter;
    }

    private void incrementCounter(String key, ExpiringCounter current, long expiresAt) {
        if (current == null) {
            ExpiringCounter created = new ExpiringCounter(expiresAt);
            created.count.incrementAndGet();
            dailyCounters.put(key, created);
        } else {
            current.count.incrementAndGet();
        }
    }

    private static String challengeKey(String channel, String scene, String target) {
        return channel + ":" + scene + ":" + target;
    }

    private static String lockKey(String channel, String principalId) {
        return channel + ":" + principalId;
    }

    private static long toExpiresAt(Duration ttl) {
        long millis = ttl == null ? 0L : Math.max(1L, ttl.toMillis());
        return System.currentTimeMillis() + millis;
    }

    private static boolean isExpired(long expiresAt) {
        return System.currentTimeMillis() > expiresAt;
    }

    private static final class ChallengeEntry {
        private final String code;
        private final long expiresAt;
        private final AtomicInteger attempts = new AtomicInteger(0);

        private ChallengeEntry(String code, long expiresAt) {
            this.code = code;
            this.expiresAt = expiresAt;
        }
    }

    private static final class ExpiringValue<V> {
        private final V value;
        private final long expiresAt;

        private ExpiringValue(V value, long expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }

    private static final class ExpiringCounter {
        private final AtomicInteger count = new AtomicInteger(0);
        private final long expiresAt;

        private ExpiringCounter(long expiresAt) {
            this.expiresAt = expiresAt;
        }
    }
}

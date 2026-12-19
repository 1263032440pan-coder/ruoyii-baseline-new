package com.xzmobile.platform.multiauth.state;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Redis-backed {@link AuthStateStore} using {@link StringRedisTemplate}, plain JSON serialization,
 * and Lua scripts for race-free atomic state verification and consumption.
 */
public class RedisAuthStateStore implements AuthStateStore {

    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;
    private static final long DAILY_COUNTER_TTL_SECONDS = Duration.ofDays(1).getSeconds();

    private final StringRedisTemplate redisTemplate;
    private final MultiAuthProperties properties;
    private final ObjectMapper objectMapper;

    private final DefaultRedisScript<String> rateLimitScript;
    private final DefaultRedisScript<String> verifyAndConsumeCodeScript;
    private final DefaultRedisScript<String> consumeStateScript;
    private final DefaultRedisScript<Long> releaseLockScript;

    public RedisAuthStateStore(StringRedisTemplate redisTemplate, MultiAuthProperties properties) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.objectMapper = new ObjectMapper();
        this.objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        this.rateLimitScript = loadScript("lua/rate_limit.lua", String.class);
        this.verifyAndConsumeCodeScript = loadScript("lua/verify_and_consume_code.lua", String.class);
        this.consumeStateScript = loadScript("lua/consume_state.lua", String.class);
        this.releaseLockScript = loadScript("lua/release_lock.lua", Long.class);
    }

    @Override
    public void saveChallengeCode(String channel, String scene, String target, String code, Duration ttl) {
        String key = codeKey(channel, scene, target);
        ChallengePayload payload = new ChallengePayload(code, 0);
        redisTemplate.opsForValue().set(key, writeJson(payload), normalizeTtl(ttl));
    }

    @Override
    public ChallengeVerifyResult verifyAndConsumeChallengeCode(
            String channel,
            String scene,
            String target,
            String inputCode,
            int maxAttempts) {
        if (!StringUtils.hasText(inputCode)) {
            return ChallengeVerifyResult.MISMATCH;
        }
        String key = codeKey(channel, scene, target);
        int effectiveMaxAttempts = Math.max(1, maxAttempts);
        String result = redisTemplate.execute(
                verifyAndConsumeCodeScript,
                List.of(key),
                inputCode,
                String.valueOf(effectiveMaxAttempts));
        if (!StringUtils.hasText(result)) {
            return ChallengeVerifyResult.EXPIRED;
        }
        return ChallengeVerifyResult.valueOf(result);
    }

    @Override
    public void saveOAuthState(String state, OAuthStatePayload payload, Duration ttl) {
        redisTemplate.opsForValue().set(oauthStateKey(state), writeJson(payload), normalizeTtl(ttl));
    }

    @Override
    public Optional<OAuthStatePayload> consumeOAuthState(String state) {
        if (!StringUtils.hasText(state)) {
            return Optional.empty();
        }
        String raw = redisTemplate.execute(consumeStateScript, List.of(oauthStateKey(state.trim())));
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        return Optional.of(readJson(raw, OAuthStatePayload.class));
    }

    @Override
    public void savePendingIdentity(String pendingToken, AuthIdentity identity, Duration ttl) {
        redisTemplate.opsForValue().set(pendingKey(pendingToken), writeJson(identity), normalizeTtl(ttl));
    }

    @Override
    public Optional<AuthIdentity> consumePendingIdentity(String pendingToken) {
        if (!StringUtils.hasText(pendingToken)) {
            return Optional.empty();
        }
        String raw = redisTemplate.execute(consumeStateScript, List.of(pendingKey(pendingToken.trim())));
        if (!StringUtils.hasText(raw)) {
            return Optional.empty();
        }
        return Optional.of(readJson(raw, AuthIdentity.class));
    }

    @Override
    public boolean markNonceIfAbsent(String nonce, Duration ttl) {
        if (!StringUtils.hasText(nonce)) {
            return false;
        }
        Boolean absent = redisTemplate.opsForValue().setIfAbsent(nonceKey(nonce.trim()), "1", normalizeTtl(ttl));
        return Boolean.TRUE.equals(absent);
    }

    @Override
    public Optional<String> tryAcquireRegisterLock(String channel, String principalId, Duration ttl) {
        String token = UUID.randomUUID().toString();
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(registerLockKey(channel, principalId), token, normalizeTtl(ttl));
        return Boolean.TRUE.equals(acquired) ? Optional.of(token) : Optional.empty();
    }

    @Override
    public void releaseRegisterLock(String channel, String principalId, String lockToken) {
        if (!StringUtils.hasText(lockToken)) {
            return;
        }
        redisTemplate.execute(releaseLockScript, List.of(registerLockKey(channel, principalId)), lockToken);
    }

    @Override
    public RateLimitResult checkAndRecordRateLimit(
            String channel,
            String target,
            String clientIp,
            Duration cooldown,
            int dailyLimitPerTarget,
            int dailyLimitPerIp) {
        String day = LocalDate.now().format(DAY_FORMATTER);
        String cooldownKey = cooldownKey(channel, target);
        String dailyTargetKey = dailyTargetKey(channel, target, day);
        boolean hasIp = StringUtils.hasText(clientIp);
        String dailyIpKey = hasIp ? dailyIpKey(clientIp.trim(), day) : dailyIpKey("_none_", day);

        long cooldownMs = (cooldown == null || cooldown.isNegative() || cooldown.isZero())
                ? 0L
                : cooldown.toMillis();
        int effectiveTargetLimit = Math.max(0, dailyLimitPerTarget);
        int effectiveIpLimit = hasIp ? Math.max(0, dailyLimitPerIp) : 0;

        String result = redisTemplate.execute(
                rateLimitScript,
                List.of(cooldownKey, dailyTargetKey, dailyIpKey),
                String.valueOf(cooldownMs),
                String.valueOf(effectiveTargetLimit),
                String.valueOf(effectiveIpLimit),
                String.valueOf(DAILY_COUNTER_TTL_SECONDS));
        if (!StringUtils.hasText(result)) {
            return RateLimitResult.ALLOWED;
        }
        return RateLimitResult.valueOf(result);
    }

    private String keyPrefix() {
        String configured = properties.getSecurity().getKeyPrefix();
        return StringUtils.hasText(configured) ? configured : "multi_auth:";
    }

    private String codeKey(String channel, String scene, String target) {
        return keyPrefix() + "code:" + channel + ":" + scene + ":" + target;
    }

    private String cooldownKey(String channel, String target) {
        return keyPrefix() + "limit:cooldown:" + channel + ":" + target;
    }

    private String dailyTargetKey(String channel, String target, String day) {
        return keyPrefix() + "limit:daily:" + channel + ":" + target + ":" + day;
    }

    private String dailyIpKey(String clientIp, String day) {
        return keyPrefix() + "limit:ip:" + clientIp + ":" + day;
    }

    private String oauthStateKey(String state) {
        return keyPrefix() + "state:" + state;
    }

    private String pendingKey(String pendingToken) {
        return keyPrefix() + "pending:" + pendingToken;
    }

    private String nonceKey(String nonce) {
        return keyPrefix() + "nonce:" + nonce;
    }

    private String registerLockKey(String channel, String principalId) {
        return keyPrefix() + "lock:reg:" + channel + ":" + principalId;
    }

    private static Duration normalizeTtl(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            return Duration.ofSeconds(1);
        }
        return ttl;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Failed to serialize auth state", ex);
        }
    }

    private <T> T readJson(String raw, Class<T> type) {
        try {
            return objectMapper.readValue(raw, type);
        } catch (JsonProcessingException ex) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Failed to deserialize auth state", ex);
        }
    }

    private static <T> DefaultRedisScript<T> loadScript(String location, Class<T> resultType) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource(location)));
        script.setResultType(resultType);
        return script;
    }

    private static final class ChallengePayload {

        private String code;
        private int attempts;

        @SuppressWarnings("unused")
        ChallengePayload() {
        }

        ChallengePayload(String code, int attempts) {
            this.code = code;
            this.attempts = attempts;
        }

        public String getCode() {
            return code;
        }

        public void setCode(String code) {
            this.code = code;
        }

        public int getAttempts() {
            return attempts;
        }

        public void setAttempts(int attempts) {
            this.attempts = attempts;
        }
    }
}

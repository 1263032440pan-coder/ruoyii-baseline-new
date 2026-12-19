package com.xzmobile.platform.multiauth.state;

import com.xzmobile.platform.multiauth.model.AuthIdentity;

import java.time.Duration;
import java.util.Optional;

/**
 * Abstraction for ephemeral authentication state storage (challenge codes, OAuth state,
 * pending tokens, anti-replay nonces, distributed registration locks, and rate limits).
 */
public interface AuthStateStore {

    void saveChallengeCode(String channel, String scene, String target, String code, Duration ttl);

    ChallengeVerifyResult verifyAndConsumeChallengeCode(
            String channel,
            String scene,
            String target,
            String inputCode,
            int maxAttempts);

    void saveOAuthState(String state, OAuthStatePayload payload, Duration ttl);

    Optional<OAuthStatePayload> consumeOAuthState(String state);

    void savePendingIdentity(String pendingToken, AuthIdentity identity, Duration ttl);

    Optional<AuthIdentity> consumePendingIdentity(String pendingToken);

    boolean markNonceIfAbsent(String nonce, Duration ttl);

    Optional<String> tryAcquireRegisterLock(String channel, String principalId, Duration ttl);

    void releaseRegisterLock(String channel, String principalId, String lockToken);

    RateLimitResult checkAndRecordRateLimit(
            String channel,
            String target,
            String clientIp,
            Duration cooldown,
            int dailyLimitPerTarget,
            int dailyLimitPerIp);
}

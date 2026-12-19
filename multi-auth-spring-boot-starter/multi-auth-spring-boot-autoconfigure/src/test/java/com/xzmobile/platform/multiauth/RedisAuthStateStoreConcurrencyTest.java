package com.xzmobile.platform.multiauth;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.state.ChallengeVerifyResult;
import com.xzmobile.platform.multiauth.state.OAuthStatePayload;
import com.xzmobile.platform.multiauth.state.RedisAuthStateStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real Redis Lua atomicity and 20-thread concurrency tests against local Redis DB 15.
 */
class RedisAuthStateStoreConcurrencyTest {

    private static final String TEST_PREFIX = "multi_auth_test:";

    private LettuceConnectionFactory connectionFactory;
    private StringRedisTemplate redisTemplate;
    private RedisAuthStateStore stateStore;

    @BeforeEach
    void setUp() {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration("127.0.0.1", 6379);
        config.setDatabase(15);
        connectionFactory = new LettuceConnectionFactory(config);
        connectionFactory.afterPropertiesSet();

        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();

        MultiAuthProperties properties = new MultiAuthProperties();
        properties.getSecurity().setKeyPrefix(TEST_PREFIX);
        stateStore = new RedisAuthStateStore(redisTemplate, properties);

        cleanupTestKeys();
    }

    @AfterEach
    void tearDown() {
        cleanupTestKeys();
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void shouldInvalidateChallengeAfterMaxWrongAttempts() {
        stateStore.saveChallengeCode("sms", "login", "13800138000", "654321", Duration.ofSeconds(300));

        for (int i = 1; i <= 4; i++) {
            ChallengeVerifyResult result = stateStore.verifyAndConsumeChallengeCode(
                    "sms", "login", "13800138000", "000000", 5);
            assertThat(result).isEqualTo(ChallengeVerifyResult.MISMATCH);
        }

        ChallengeVerifyResult fifth = stateStore.verifyAndConsumeChallengeCode(
                "sms", "login", "13800138000", "000000", 5);
        assertThat(fifth).isEqualTo(ChallengeVerifyResult.ATTEMPTS_EXCEEDED);

        ChallengeVerifyResult sixthWithCorrectCode = stateStore.verifyAndConsumeChallengeCode(
                "sms", "login", "13800138000", "654321", 5);
        assertThat(sixthWithCorrectCode).isEqualTo(ChallengeVerifyResult.EXPIRED);
    }

    @Test
    void shouldAllowOnlyOneThreadOutOf20ToConsumeChallengeCode() throws Exception {
        stateStore.saveChallengeCode("sms", "login", "13900139000", "888666", Duration.ofSeconds(300));

        int threads = 20;
        AtomicInteger okCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        runConcurrently(threads, () -> {
            ChallengeVerifyResult result = stateStore.verifyAndConsumeChallengeCode(
                    "sms", "login", "13900139000", "888666", 5);
            if (result == ChallengeVerifyResult.OK) {
                okCount.incrementAndGet();
            } else {
                failCount.incrementAndGet();
            }
        });

        assertThat(okCount.get()).isEqualTo(1);
        assertThat(failCount.get()).isEqualTo(threads - 1);
    }

    @Test
    void shouldAllowOnlyOneThreadOutOf20ToConsumeOAuthStateAndPendingToken() throws Exception {
        String state = "state-concurrent-001";
        stateStore.saveOAuthState(
                state,
                new OAuthStatePayload("wechat-mp", "default", "http://127.0.0.1:46298", "snsapi_userinfo", Map.of()),
                Duration.ofSeconds(300));

        String pendingToken = "pending-concurrent-001";
        stateStore.savePendingIdentity(
                pendingToken,
                AuthIdentity.builder().channel("wechat-mp").principalId("openid_001").openId("openid_001").build(),
                Duration.ofSeconds(300));

        assertAllKeysPrefixed();

        int threads = 20;
        AtomicInteger stateWinnerCount = new AtomicInteger(0);
        runConcurrently(threads, () -> {
            Optional<OAuthStatePayload> payload = stateStore.consumeOAuthState(state);
            if (payload.isPresent()) {
                stateWinnerCount.incrementAndGet();
            }
        });
        assertThat(stateWinnerCount.get()).isEqualTo(1);

        AtomicInteger pendingWinnerCount = new AtomicInteger(0);
        runConcurrently(threads, () -> {
            Optional<AuthIdentity> identity = stateStore.consumePendingIdentity(pendingToken);
            if (identity.isPresent()) {
                pendingWinnerCount.incrementAndGet();
            }
        });
        assertThat(pendingWinnerCount.get()).isEqualTo(1);
    }

    @Test
    void shouldGrantRegisterLockToOnlyOneThreadAndPreventWrongTokenRelease() throws Exception {
        int threads = 20;
        List<String> acquiredTokens = java.util.Collections.synchronizedList(new ArrayList<>());

        runConcurrently(threads, () -> {
            Optional<String> token = stateStore.tryAcquireRegisterLock(
                    "wechat-mp", "openid_001", Duration.ofSeconds(10));
            token.ifPresent(acquiredTokens::add);
        });

        assertThat(acquiredTokens).hasSize(1);
        String ownerToken = acquiredTokens.get(0);

        // Wrong lock token must NOT delete the owner's lock
        stateStore.releaseRegisterLock("wechat-mp", "openid_001", "wrong-token-xyz");
        assertThat(stateStore.tryAcquireRegisterLock("wechat-mp", "openid_001", Duration.ofSeconds(10))).isEmpty();

        // Owner token releases cleanly and a new caller can acquire again
        stateStore.releaseRegisterLock("wechat-mp", "openid_001", ownerToken);
        Optional<String> reacquired = stateStore.tryAcquireRegisterLock(
                "wechat-mp", "openid_001", Duration.ofSeconds(10));
        assertThat(reacquired).isPresent();
        stateStore.releaseRegisterLock("wechat-mp", "openid_001", reacquired.get());
    }

    private void assertAllKeysPrefixed() {
        Set<String> allKeys = redisTemplate.keys("*");
        assertThat(allKeys).isNotNull().isNotEmpty();
        assertThat(allKeys).allMatch(key -> key.startsWith(TEST_PREFIX));
    }

    private void cleanupTestKeys() {
        Set<String> keys = redisTemplate.keys(TEST_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private static void runConcurrently(int threads, Runnable task) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    task.run();
                    return null;
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }
}

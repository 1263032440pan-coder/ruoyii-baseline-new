package com.xzmobile.platform.multiauth.channel;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import com.xzmobile.platform.multiauth.state.ChallengeVerifyResult;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Objects;

/**
 * Template base class for asynchronous challenge-based channels (such as SMS or email OTP).
 * Enforces code generation, TTL persistence, and atomic verify-and-consume with attempt limits.
 */
public abstract class AbstractChallengeChannelAdapter implements AuthChannelAdapter {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    protected final AuthStateStore stateStore;
    protected final MultiAuthProperties properties;

    protected AbstractChallengeChannelAdapter(AuthStateStore stateStore, MultiAuthProperties properties) {
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public final void sendChallenge(ChallengeSendRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Challenge send request must not be null");
        }
        String appKey = request.resolvedAppKey();
        if (!supportsAppKey(appKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported appKey [" + appKey + "] for channel [" + channel() + "]");
        }
        String scene = request.resolvedScene();
        String target = normalizeAndValidateTarget(request.getTarget());
        String code = generateNumericCode(getCodeLength());
        long ttlSeconds = Math.max(1L, properties.getSecurity().getCodeTtlSeconds());
        stateStore.saveChallengeCode(channel(), scene, target, code, Duration.ofSeconds(ttlSeconds));
        AuthContext safeContext = context != null ? context : AuthContext.empty();
        doSendChallenge(appKey, target, code, scene, safeContext);
    }

    @Override
    public final AuthIdentity authenticate(AuthLoginRequest request, AuthContext context) {
        if (request == null) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Auth login request must not be null");
        }
        String appKey = request.resolvedAppKey();
        if (!supportsAppKey(appKey)) {
            throw new MultiAuthException(
                    AuthErrorCode.CHANNEL_NOT_SUPPORTED,
                    "Unsupported appKey [" + appKey + "] for channel [" + channel() + "]");
        }
        String scene = StringUtils.hasText(request.getScene())
                ? request.getScene().trim()
                : ChallengeSendRequest.DEFAULT_SCENE;
        String target = normalizeAndValidateTarget(request.getPrincipal());
        if (!StringUtils.hasText(request.getCredential())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Challenge code must not be empty");
        }

        int maxAttempts = Math.max(1, properties.getSecurity().getMaxVerifyAttempts());
        ChallengeVerifyResult verifyResult = stateStore.verifyAndConsumeChallengeCode(
                channel(),
                scene,
                target,
                request.getCredential().trim(),
                maxAttempts);

        if (verifyResult == ChallengeVerifyResult.ATTEMPTS_EXCEEDED) {
            throw new MultiAuthException(
                    AuthErrorCode.CHALLENGE_ATTEMPTS_EXCEEDED,
                    "Maximum challenge verification attempts exceeded");
        }
        if (verifyResult != ChallengeVerifyResult.OK) {
            throw new MultiAuthException(
                    AuthErrorCode.CHALLENGE_EXPIRED_OR_INVALID,
                    "Challenge code is expired or invalid");
        }

        AuthContext safeContext = context != null ? context : AuthContext.empty();
        AuthIdentity identity = buildIdentity(appKey, target, request, safeContext);
        if (identity == null || !StringUtils.hasText(identity.getPrincipalId())) {
            throw new MultiAuthException(
                    AuthErrorCode.BAD_REQUEST,
                    "Challenge adapter returned an empty identity");
        }
        if (!StringUtils.hasText(identity.getChannel())) {
            identity.setChannel(channel());
        }
        if (!StringUtils.hasText(identity.getAppKey())) {
            identity.setAppKey(appKey);
        }
        return identity;
    }

    /**
     * Normalize and validate the challenge target (e.g. phone number or lowercase email).
     */
    protected String normalizeAndValidateTarget(String rawTarget) {
        if (!StringUtils.hasText(rawTarget)) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Challenge target must not be empty");
        }
        return rawTarget.trim();
    }

    /**
     * Number of numeric digits in generated verification codes.
     */
    protected int getCodeLength() {
        return Math.max(4, properties.getSecurity().getCodeLength());
    }

    /**
     * Deliver the generated challenge code to the target recipient.
     */
    protected abstract void doSendChallenge(
            String appKey,
            String target,
            String code,
            String scene,
            AuthContext context);

    /**
     * Construct the standardized {@link AuthIdentity} after challenge verification succeeds.
     */
    protected abstract AuthIdentity buildIdentity(
            String appKey,
            String target,
            AuthLoginRequest request,
            AuthContext context);

    protected String generateNumericCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(SECURE_RANDOM.nextInt(10));
        }
        return sb.toString();
    }
}

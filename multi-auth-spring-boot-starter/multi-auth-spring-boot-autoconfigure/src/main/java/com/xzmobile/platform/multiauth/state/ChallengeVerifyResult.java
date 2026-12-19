package com.xzmobile.platform.multiauth.state;

/**
 * Atomic result of verifying and consuming a challenge code.
 */
public enum ChallengeVerifyResult {
    OK,
    EXPIRED,
    MISMATCH,
    ATTEMPTS_EXCEEDED
}

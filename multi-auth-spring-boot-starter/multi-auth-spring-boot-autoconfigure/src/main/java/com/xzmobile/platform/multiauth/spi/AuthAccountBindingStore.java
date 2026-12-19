package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;

import java.util.List;

/**
 * Optional host SPI for managing multi-channel bindings of an already-authenticated user {@code <U>}.
 * Completely decoupled from SQL, ORM (MyBatis/JPA), table schema, and primary-key type.
 *
 * @param <U> host user domain type
 */
public interface AuthAccountBindingStore<U> {

    /**
     * Determine whether two host user instances represent the same business account.
     */
    boolean isSameUser(U userA, U userB);

    /**
     * List all active login channels bound to {@code currentUser}.
     * When the account has a password configured, include a {@code channel="password", appKey="default"} entry.
     */
    List<AuthChannelBinding> findBindings(U currentUser, AuthContext context);

    /**
     * Persist a verified channel binding to {@code currentUser}.
     * For {@code channel="password"}, {@code rawCredential} carries the validated plaintext password
     * (host encodes and stores it); for other channels {@code rawCredential} is {@code null}.
     */
    AuthChannelBinding saveBinding(
            U currentUser,
            AuthIdentity verifiedIdentity,
            String rawCredential,
            AuthContext context);

    /**
     * Remove the specified {@code (channel, appKey)} binding from {@code currentUser}.
     */
    void removeBinding(U currentUser, String channel, String appKey, AuthContext context);

    /**
     * Optional hook providing the default login username when setting an initial password
     * without an explicit {@code principal} in the request.
     */
    default String resolveDefaultUsername(U currentUser, AuthContext context) {
        return null;
    }
}

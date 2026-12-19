package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthContext;

/**
 * Optional host SPI enabling the built-in username/password authentication channel.
 *
 * @param <U> host user representation
 */
public interface PasswordAuthenticator<U> {

    /**
     * Authenticate username and raw password and return the verified host user.
     */
    U authenticate(String username, String rawPassword, AuthContext context);

    /**
     * Optional hook to validate password strength/rules before registration.
     */
    default void validateForRegister(String username, String rawPassword, AuthContext context) {
    }
}

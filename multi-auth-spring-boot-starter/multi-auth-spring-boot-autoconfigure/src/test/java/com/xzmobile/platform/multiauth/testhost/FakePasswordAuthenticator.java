package com.xzmobile.platform.multiauth.testhost;

import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.spi.PasswordAuthenticator;

/**
 * In-memory {@link PasswordAuthenticator} backed by {@link InMemoryUserResolver}.
 */
public class FakePasswordAuthenticator implements PasswordAuthenticator<TestUser> {

    private final InMemoryUserResolver userResolver;

    public FakePasswordAuthenticator(InMemoryUserResolver userResolver) {
        this.userResolver = userResolver;
    }

    @Override
    public TestUser authenticate(String username, String rawPassword, AuthContext context) {
        TestUser user = userResolver.findByUsername("default", username)
                .orElseThrow(() -> new MultiAuthException(
                        AuthErrorCode.INVALID_CREDENTIALS,
                        "Invalid username or password"));
        if (user.getPassword() == null || !user.getPassword().equals(rawPassword)) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Invalid username or password");
        }
        return user;
    }
}

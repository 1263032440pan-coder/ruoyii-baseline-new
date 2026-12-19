package com.xzmobile.platform.multiauth.testhost;

import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.spi.AuthTokenIssuer;

/**
 * Dummy token issuer returning a deterministic token string for fake host tests.
 */
public class DummyTokenIssuer implements AuthTokenIssuer<TestUser, String> {

    @Override
    public String issue(TestUser user, AuthIdentity identity, AuthContext context) {
        return "token:" + user.getUserId() + ":" + identity.getChannel();
    }
}

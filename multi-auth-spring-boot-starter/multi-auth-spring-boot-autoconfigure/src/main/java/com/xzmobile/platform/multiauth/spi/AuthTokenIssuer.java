package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;

/**
 * Required host SPI for issuing a host-specific business session/token once authentication succeeds.
 *
 * @param <U> host user representation
 * @param <T> host token response type
 */
public interface AuthTokenIssuer<U, T> {

    /**
     * Issue a business token for the authenticated host user.
     */
    T issue(U user, AuthIdentity identity, AuthContext context);
}

package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;

import java.util.Optional;

/**
 * Required host SPI for resolving, registering, and binding users across arbitrary channels
 * without coupling the starter to any persistence schema or ORM.
 *
 * @param <U> host user representation
 */
public interface AuthUserResolver<U> {

    /**
     * Find an existing host user by the verified channel identity.
     */
    Optional<U> findUser(AuthIdentity identity, AuthContext context);

    /**
     * Register a new host user for the verified channel identity and optional registration payload.
     */
    U registerUser(AuthIdentity identity, AuthRegisterPayload payload, AuthContext context);

    /**
     * Bind a verified pending identity to an existing host account.
     */
    default U bindUser(AuthIdentity identity, AuthBindPayload payload, AuthContext context) {
        throw new MultiAuthException(AuthErrorCode.UNSUPPORTED_OPERATION, "当前服务未开启账号绑定");
    }
}

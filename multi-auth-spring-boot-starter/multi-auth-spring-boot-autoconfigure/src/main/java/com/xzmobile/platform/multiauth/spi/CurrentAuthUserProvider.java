package com.xzmobile.platform.multiauth.spi;

import com.xzmobile.platform.multiauth.model.AuthContext;

/**
 * Optional SPI used only by {@code MultiAuthAccountController} (when {@code multi-auth.web.enabled=true})
 * to resolve the currently authenticated user {@code <U>} from the host security framework.
 *
 * @param <U> host user domain type
 */
@FunctionalInterface
public interface CurrentAuthUserProvider<U> {

    /**
     * Resolve the currently authenticated user; throw {@code MultiAuthException(INVALID_CREDENTIALS, ...)}
     * or a host authentication exception if not logged in.
     */
    U requireCurrentUser(AuthContext context);
}

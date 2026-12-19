package com.xzmobile.platform.multiauth.account;

import com.xzmobile.platform.multiauth.model.AuthAccountBindRequest;
import com.xzmobile.platform.multiauth.model.AuthAccountUnbindRequest;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;

import java.util.List;

/**
 * Unified account-level multi-channel binding management facade for authenticated users.
 *
 * @param <U> host user type
 */
public interface MultiAuthAccountOperations<U> {

    /**
     * List all login channels bound to {@code currentUser} with masked principals and computed {@code removable} flags.
     */
    List<AuthChannelBinding> listBindings(U currentUser, AuthContext context);

    /**
     * Bind a new login channel (or set an initial password for a passwordless user) on {@code currentUser}.
     */
    AuthChannelBinding bindChannel(U currentUser, AuthAccountBindRequest request, AuthContext context);

    /**
     * Safely unbind a non-password login channel from {@code currentUser} while preventing account lockout.
     */
    void unbindChannel(U currentUser, AuthAccountUnbindRequest request, AuthContext context);
}

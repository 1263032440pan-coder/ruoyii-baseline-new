package com.xzmobile.platform.multiauth.core;

import com.xzmobile.platform.multiauth.model.AuthBindPayload;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.model.AuthResult;
import com.xzmobile.platform.multiauth.model.ChallengeSendRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeRequest;
import com.xzmobile.platform.multiauth.model.OAuthAuthorizeUrlResponse;

/**
 * Core orchestration contract invoked by {@code MultiAuthController} and host facades.
 */
public interface MultiAuthOperations {

    OAuthAuthorizeUrlResponse authorizeUrl(OAuthAuthorizeRequest request, AuthContext context);

    void sendChallenge(ChallengeSendRequest request, AuthContext context);

    AuthResult<?> login(AuthLoginRequest request, AuthContext context);

    AuthResult<?> register(AuthRegisterPayload payload, AuthContext context);

    AuthResult<?> bind(AuthBindPayload payload, AuthContext context);
}

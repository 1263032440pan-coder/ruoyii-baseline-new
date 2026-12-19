package com.xzmobile.platform.multiauth.web;

import com.xzmobile.platform.multiauth.account.MultiAuthAccountOperations;
import com.xzmobile.platform.multiauth.model.AuthAccountBindRequest;
import com.xzmobile.platform.multiauth.model.AuthAccountUnbindRequest;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.spi.CurrentAuthUserProvider;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * Optional out-of-the-box REST entry points for authenticated account channel binding management
 * under {@code ${multi-auth.web.base-path:/auth}/account}.
 * Activated only when {@code multi-auth.web.enabled=true} and a {@link CurrentAuthUserProvider} bean exists.
 *
 * @param <U> host user type
 */
@RestController
@RequestMapping("${multi-auth.web.base-path:/auth}/account")
public class MultiAuthAccountController<U> {

    private final MultiAuthAccountOperations<U> accountOperations;
    private final CurrentAuthUserProvider<U> currentUserProvider;

    public MultiAuthAccountController(
            MultiAuthAccountOperations<U> accountOperations,
            CurrentAuthUserProvider<U> currentUserProvider) {
        this.accountOperations = Objects.requireNonNull(accountOperations, "accountOperations must not be null");
        this.currentUserProvider = Objects.requireNonNull(currentUserProvider, "currentUserProvider must not be null");
    }

    @GetMapping("/bindings")
    public List<AuthChannelBinding> listBindings(HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        U currentUser = currentUserProvider.requireCurrentUser(context);
        return accountOperations.listBindings(currentUser, context);
    }

    @PostMapping("/bind")
    public AuthChannelBinding bindChannel(
            @RequestBody AuthAccountBindRequest request,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        U currentUser = currentUserProvider.requireCurrentUser(context);
        return accountOperations.bindChannel(currentUser, request, context);
    }

    @DeleteMapping("/bindings/{channel}")
    public ResponseEntity<Void> unbindChannel(
            @PathVariable("channel") String channel,
            @RequestParam(value = "appKey", required = false) String appKey,
            HttpServletRequest httpRequest) {
        AuthContext context = AuthContextExtractor.from(httpRequest);
        U currentUser = currentUserProvider.requireCurrentUser(context);
        AuthAccountUnbindRequest request = new AuthAccountUnbindRequest();
        request.setChannel(channel);
        if (StringUtils.hasText(appKey)) {
            request.setAppKey(appKey);
        }
        accountOperations.unbindChannel(currentUser, request, context);
        return ResponseEntity.ok().build();
    }
}

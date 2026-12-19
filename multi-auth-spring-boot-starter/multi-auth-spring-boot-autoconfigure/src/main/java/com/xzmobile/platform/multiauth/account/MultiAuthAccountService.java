package com.xzmobile.platform.multiauth.account;

import com.xzmobile.platform.multiauth.autoconfigure.MultiAuthProperties;
import com.xzmobile.platform.multiauth.channel.AuthChannelAdapter;
import com.xzmobile.platform.multiauth.channel.password.PasswordAuthAdapter;
import com.xzmobile.platform.multiauth.core.AuthChannelRegistry;
import com.xzmobile.platform.multiauth.exception.AuthErrorCode;
import com.xzmobile.platform.multiauth.exception.MultiAuthException;
import com.xzmobile.platform.multiauth.model.AuthAccountBindRequest;
import com.xzmobile.platform.multiauth.model.AuthAccountUnbindRequest;
import com.xzmobile.platform.multiauth.model.AuthChannelBinding;
import com.xzmobile.platform.multiauth.model.AuthContext;
import com.xzmobile.platform.multiauth.model.AuthIdentity;
import com.xzmobile.platform.multiauth.model.AuthLoginRequest;
import com.xzmobile.platform.multiauth.model.AuthRegisterPayload;
import com.xzmobile.platform.multiauth.spi.AuthAccountBindingStore;
import com.xzmobile.platform.multiauth.spi.AuthUserResolver;
import com.xzmobile.platform.multiauth.state.AuthStateStore;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Core orchestration for authenticated account multi-channel binding, initial password setup,
 * and anti-lockout channel unbinding.
 *
 * @param <U> host user type
 */
public class MultiAuthAccountService<U> implements MultiAuthAccountOperations<U> {

    public static final String BIND_SCENE = "bind";

    private final AuthChannelRegistry channelRegistry;
    private final AuthUserResolver<U> userResolver;
    private final AuthAccountBindingStore<U> bindingStore;
    private final AuthStateStore stateStore;
    private final MultiAuthProperties properties;

    public MultiAuthAccountService(
            AuthChannelRegistry channelRegistry,
            AuthUserResolver<U> userResolver,
            AuthAccountBindingStore<U> bindingStore,
            AuthStateStore stateStore,
            MultiAuthProperties properties) {
        this.channelRegistry = Objects.requireNonNull(channelRegistry, "channelRegistry must not be null");
        this.userResolver = Objects.requireNonNull(userResolver, "userResolver must not be null");
        this.bindingStore = Objects.requireNonNull(bindingStore, "bindingStore must not be null");
        this.stateStore = Objects.requireNonNull(stateStore, "stateStore must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public List<AuthChannelBinding> listBindings(U currentUser, AuthContext context) {
        requireCurrentUser(currentUser);
        AuthContext safeContext = safeContext(context);
        List<AuthChannelBinding> validBindings = sanitizeBindings(bindingStore.findBindings(currentUser, safeContext));
        int distinctChannelCount = countDistinctChannels(validBindings);
        List<AuthChannelBinding> views = new ArrayList<>(validBindings.size());
        for (AuthChannelBinding binding : validBindings) {
            views.add(toDisplayBinding(binding, distinctChannelCount));
        }
        return Collections.unmodifiableList(views);
    }

    @Override
    public AuthChannelBinding bindChannel(U currentUser, AuthAccountBindRequest request, AuthContext context) {
        requireCurrentUser(currentUser);
        if (request == null || !StringUtils.hasText(request.getChannel())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Bind channel must not be empty");
        }
        String channel = normalizeChannel(request.getChannel());
        String appKey = request.resolvedAppKey();
        AuthContext safeContext = safeContext(context);
        AuthChannelAdapter adapter = channelRegistry.getRequiredAdapter(channel, appKey);

        clearDecryptedCredential(safeContext);
        try {
            AuthIdentity verifiedIdentity;
            String rawCredential = null;
            if (PasswordAuthAdapter.CHANNEL.equals(channel)) {
                if (hasPasswordBinding(currentUser, safeContext)) {
                    throw new MultiAuthException(
                            AuthErrorCode.IDENTITY_ALREADY_BOUND,
                            "Password is already set for current account; please use password change flow");
                }
                String username = StringUtils.hasText(request.getPrincipal())
                        ? request.getPrincipal().trim()
                        : bindingStore.resolveDefaultUsername(currentUser, safeContext);
                if (!StringUtils.hasText(username)) {
                    throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Username must not be empty");
                }
                if (!StringUtils.hasText(request.getCredential())) {
                    throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Password credential must not be empty");
                }
                AuthRegisterPayload registerPayload = new AuthRegisterPayload();
                registerPayload.setChannel(PasswordAuthAdapter.CHANNEL);
                registerPayload.setAppKey(appKey);
                registerPayload.setPrincipal(username.trim());
                registerPayload.setCredential(request.getCredential());
                verifiedIdentity = adapter.prepareForRegister(registerPayload, safeContext);

                String decrypted = safeContext.getAttribute(AuthContext.ATTR_DECRYPTED_CREDENTIAL, String.class);
                rawCredential = StringUtils.hasText(decrypted) ? decrypted : request.getCredential();
            } else {
                AuthLoginRequest verifyRequest = new AuthLoginRequest();
                verifyRequest.setChannel(adapter.channel());
                verifyRequest.setAppKey(appKey);
                verifyRequest.setScene(BIND_SCENE);
                verifyRequest.setPrincipal(request.getPrincipal());
                verifyRequest.setCredential(StringUtils.hasText(request.getOauthCode())
                        ? request.getOauthCode().trim()
                        : request.getCredential());
                verifyRequest.setState(request.getState());
                verifyRequest.setExtras(request.getExtras());
                verifiedIdentity = adapter.authenticate(verifyRequest, safeContext);
            }

            validateIdentity(verifiedIdentity);

            Duration lockTtl = Duration.ofSeconds(Math.max(1L, properties.getSecurity().getRegisterLockTtlSeconds()));
            String lockToken = stateStore.tryAcquireRegisterLock(
                            verifiedIdentity.getChannel(),
                            verifiedIdentity.getPrincipalId(),
                            lockTtl)
                    .orElseThrow(() -> new MultiAuthException(
                            AuthErrorCode.CONCURRENT_AUTH_LOCKED,
                            "Concurrent channel binding in progress, please retry"));
            try {
                if (PasswordAuthAdapter.CHANNEL.equals(verifiedIdentity.getChannel())
                        && hasPasswordBinding(currentUser, safeContext)) {
                    throw new MultiAuthException(
                            AuthErrorCode.IDENTITY_ALREADY_BOUND,
                            "Password is already set for current account; please use password change flow");
                }

                Optional<U> existing = userResolver.findUser(verifiedIdentity, safeContext);
                if (existing.isPresent() && !bindingStore.isSameUser(currentUser, existing.get())) {
                    throw new MultiAuthException(
                            AuthErrorCode.IDENTITY_ALREADY_BOUND,
                            "Authentication identity is already bound to another account");
                }

                AuthChannelBinding saved = bindingStore.saveBinding(
                        currentUser, verifiedIdentity, rawCredential, safeContext);
                int distinctChannelCount = Math.max(1,
                        countDistinctChannels(sanitizeBindings(bindingStore.findBindings(currentUser, safeContext))));
                return normalizeSavedBinding(saved, verifiedIdentity, distinctChannelCount);
            } finally {
                stateStore.releaseRegisterLock(
                        verifiedIdentity.getChannel(),
                        verifiedIdentity.getPrincipalId(),
                        lockToken);
            }
        } finally {
            clearDecryptedCredential(safeContext);
        }
    }

    @Override
    public void unbindChannel(U currentUser, AuthAccountUnbindRequest request, AuthContext context) {
        requireCurrentUser(currentUser);
        if (request == null || !StringUtils.hasText(request.getChannel())) {
            throw new MultiAuthException(AuthErrorCode.BAD_REQUEST, "Unbind channel must not be empty");
        }
        String channel = normalizeChannel(request.getChannel());
        String appKey = request.resolvedAppKey();
        if (PasswordAuthAdapter.CHANNEL.equals(channel)) {
            throw new MultiAuthException(
                    AuthErrorCode.UNSUPPORTED_OPERATION,
                    "Password channel cannot be unbound");
        }

        AuthContext safeContext = safeContext(context);
        List<AuthChannelBinding> validBindings = sanitizeBindings(bindingStore.findBindings(currentUser, safeContext));
        boolean found = false;
        int remainingCount = 0;
        for (AuthChannelBinding binding : validBindings) {
            if (matchesChannelAndAppKey(binding, channel, appKey)) {
                found = true;
            } else {
                remainingCount++;
            }
        }
        if (!found) {
            return;
        }
        if (remainingCount < 1) {
            throw new MultiAuthException(
                    AuthErrorCode.CANNOT_UNBIND_LAST_CHANNEL,
                    "Cannot unbind the last remaining login channel");
        }
        bindingStore.removeBinding(currentUser, channel, appKey, safeContext);
    }

    private boolean hasPasswordBinding(U currentUser, AuthContext safeContext) {
        for (AuthChannelBinding binding : sanitizeBindings(bindingStore.findBindings(currentUser, safeContext))) {
            if (PasswordAuthAdapter.CHANNEL.equals(normalizeChannel(binding.getChannel()))) {
                return true;
            }
        }
        return false;
    }

    private static List<AuthChannelBinding> sanitizeBindings(List<AuthChannelBinding> rawBindings) {
        if (rawBindings == null || rawBindings.isEmpty()) {
            return List.of();
        }
        List<AuthChannelBinding> valid = new ArrayList<>(rawBindings.size());
        for (AuthChannelBinding binding : rawBindings) {
            if (binding != null && StringUtils.hasText(binding.getChannel())) {
                valid.add(binding);
            }
        }
        return valid;
    }

    private static int countDistinctChannels(List<AuthChannelBinding> validBindings) {
        if (validBindings.isEmpty()) {
            return 0;
        }
        Set<String> distinctKeys = new HashSet<>(validBindings.size());
        for (AuthChannelBinding binding : validBindings) {
            distinctKeys.add(normalizeChannel(binding.getChannel()) + "\0" + binding.resolvedAppKey());
        }
        return distinctKeys.size();
    }

    private static AuthChannelBinding toDisplayBinding(AuthChannelBinding source, int totalCount) {
        String channel = normalizeChannel(source.getChannel());
        String appKey = source.resolvedAppKey();
        boolean removable = !PasswordAuthAdapter.CHANNEL.equals(channel) && totalCount > 1;
        return AuthChannelBinding.builder()
                .channel(channel)
                .appKey(appKey)
                .maskedPrincipal(PrincipalMasker.mask(channel, source.getMaskedPrincipal()))
                .nickname(source.getNickname())
                .avatar(source.getAvatar())
                .boundAt(source.getBoundAt())
                .removable(removable)
                .build();
    }

    private static AuthChannelBinding normalizeSavedBinding(
            AuthChannelBinding saved,
            AuthIdentity verifiedIdentity,
            int totalCount) {
        String channel = saved != null && StringUtils.hasText(saved.getChannel())
                ? normalizeChannel(saved.getChannel())
                : normalizeChannel(verifiedIdentity.getChannel());
        String appKey = saved != null
                ? saved.resolvedAppKey()
                : (StringUtils.hasText(verifiedIdentity.getAppKey())
                        ? verifiedIdentity.getAppKey().trim()
                        : AuthLoginRequest.DEFAULT_APP_KEY);
        String rawPrincipal = saved != null && StringUtils.hasText(saved.getMaskedPrincipal())
                ? saved.getMaskedPrincipal()
                : verifiedIdentity.getPrincipalId();
        boolean removable = !PasswordAuthAdapter.CHANNEL.equals(channel) && totalCount > 1;
        return AuthChannelBinding.builder()
                .channel(channel)
                .appKey(appKey)
                .maskedPrincipal(PrincipalMasker.mask(channel, rawPrincipal))
                .nickname(saved != null && StringUtils.hasText(saved.getNickname())
                        ? saved.getNickname()
                        : verifiedIdentity.getNickname())
                .avatar(saved != null && StringUtils.hasText(saved.getAvatar())
                        ? saved.getAvatar()
                        : verifiedIdentity.getAvatar())
                .boundAt(saved != null ? saved.getBoundAt() : null)
                .removable(removable)
                .build();
    }

    private static boolean matchesChannelAndAppKey(AuthChannelBinding binding, String channel, String appKey) {
        return normalizeChannel(binding.getChannel()).equals(channel)
                && binding.resolvedAppKey().equals(appKey);
    }

    private static void validateIdentity(AuthIdentity identity) {
        if (identity == null
                || !StringUtils.hasText(identity.getChannel())
                || !StringUtils.hasText(identity.getPrincipalId())) {
            throw new MultiAuthException(
                    AuthErrorCode.THIRD_PARTY_API_ERROR,
                    "Authentication channel returned an incomplete identity");
        }
    }

    private static String normalizeChannel(String channel) {
        return channel.trim().toLowerCase(Locale.ROOT);
    }

    private static AuthContext safeContext(AuthContext context) {
        return context != null ? context : AuthContext.empty();
    }

    private static void clearDecryptedCredential(AuthContext context) {
        if (context != null && context.getAttributes() != null) {
            context.getAttributes().remove(AuthContext.ATTR_DECRYPTED_CREDENTIAL);
        }
    }

    private void requireCurrentUser(U currentUser) {
        if (currentUser == null) {
            throw new MultiAuthException(AuthErrorCode.INVALID_CREDENTIALS, "Authenticated user is required");
        }
    }
}

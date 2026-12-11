package com.exchange.bff.auth;

import com.exchange.bff.auth.dto.LoginOutcome;
import com.exchange.bff.auth.google.GoogleIdentity;
import com.exchange.bff.auth.google.GoogleTokenVerifier;
import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.identity.UserStatus;
import com.exchange.user.identity.external.ExternalProvider;
import com.exchange.user.identity.external.UserExternalIdentity;
import com.exchange.user.identity.external.UserExternalIdentityRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleAuthService {

    private final ObjectProvider<GoogleTokenVerifier> verifier;
    private final UserRepository users;
    private final UserExternalIdentityRepository identities;
    private final UserAuthEventRepository authEvents;
    private final LoginChallengeStore challenges;
    private final AuthService authService;
    private final EmailVerificationService emailVerification;
    private final PasswordEncoder passwordEncoder;

    public GoogleAuthService(ObjectProvider<GoogleTokenVerifier> verifier,
                             UserRepository users,
                             UserExternalIdentityRepository identities,
                             UserAuthEventRepository authEvents,
                             LoginChallengeStore challenges,
                             AuthService authService,
                             EmailVerificationService emailVerification,
                             PasswordEncoder passwordEncoder) {
        this.verifier = verifier;
        this.users = users;
        this.identities = identities;
        this.authEvents = authEvents;
        this.challenges = challenges;
        this.authService = authService;
        this.emailVerification = emailVerification;
        this.passwordEncoder = passwordEncoder;
    }

    /** An account with a second factor is still challenged, or 2FA is bypassable through the Google account. */
    @Transactional
    public LoginOutcome signIn(String idToken, String ipAddress, String userAgent) {
        GoogleTokenVerifier tokenVerifier = verifier.getIfAvailable();
        if (tokenVerifier == null) {
            throw new ApiException(BffHttpErrorCode.GOOGLE_SIGN_IN_UNAVAILABLE);
        }
        GoogleIdentity identity = tokenVerifier.verify(idToken);

        User user = identities
                .findByProviderAndSubject(ExternalProvider.GOOGLE, identity.subject())
                .map(link -> {
                    link.setLastLoginAt(Instant.now());
                    identities.save(link);
                    return users.findById(link.getUserId()).orElseThrow(
                            () -> new ApiException(BffHttpErrorCode.INVALID_CREDENTIALS));
                })
                .orElseGet(() -> linkOrCreate(identity, ipAddress));

        if (!user.canLogIn()) {
            recordFailure(user.getId(), identity.email(), ipAddress,
                    "ACCOUNT_" + user.getStatus());
            throw new ApiException(BffHttpErrorCode.INVALID_CREDENTIALS);
        }

        if (user.isMfaEnabled()) {
            return LoginOutcome.mfaRequired(challenges.issue(user.getId()));
        }
        return LoginOutcome.authenticated(
                authService.mintSession(user, user.getEmail(), ipAddress, userAgent));
    }

    @Transactional(readOnly = true)
    public List<UserExternalIdentity> linkedIdentities(Long userId) {
        return identities.findByUserId(userId);
    }

    @Transactional
    public void unlinkGoogle(User user, String rawPassword, String ipAddress) {
        UserExternalIdentity link = identities
                .findByUserIdAndProvider(user.getId(), ExternalProvider.GOOGLE)
                .orElseThrow(() -> new ApiException(BffHttpErrorCode.GOOGLE_NOT_LINKED));

        if (user.getPasswordHash() == null) {
            throw new ApiException(BffHttpErrorCode.PASSWORD_REQUIRED_BEFORE_UNLINK);
        }
        if (rawPassword == null
                || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            recordFailure(user.getId(), user.getEmail(), ipAddress, "UNLINK_BAD_PASSWORD");
            throw new ApiException(BffHttpErrorCode.INVALID_CREDENTIALS);
        }

        identities.delete(link);
        authEvents.save(UserAuthEvent.builder()
                .userId(user.getId())
                .emailAttempted(user.getEmail())
                .eventType(AuthEventType.EXTERNAL_IDENTITY_UNLINKED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .metadata("{\"provider\":\"GOOGLE\"}")
                .build());
    }

    /** Linking on email alone is an account takeover: Google and our own emailed code must both have verified it. */
    private User linkOrCreate(GoogleIdentity identity, String ipAddress) {
        if (identity.email() == null || identity.email().isBlank()) {
            throw new ApiException(BffHttpErrorCode.INVALID_GOOGLE_TOKEN);
        }
        Optional<User> existing = users.findByEmail(identity.email());

        if (existing.isPresent()) {
            User account = existing.get();
            if (!identity.emailVerified() || !account.isEmailVerified() || !account.canLogIn()) {
                recordFailure(account.getId(), identity.email(), ipAddress,
                        "GOOGLE_LINK_REFUSED");
                throw new ApiException(BffHttpErrorCode.ACCOUNT_EXISTS_USE_PASSWORD);
            }
            link(account, identity);
            return account;
        }

        User created = new User(identity.email(), null);
        created.setEmailVerified(identity.emailVerified());
        created = users.save(created);

        authEvents.save(UserAuthEvent.builder()
                .userId(created.getId())
                .emailAttempted(identity.email())
                .eventType(AuthEventType.REGISTERED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .metadata("{\"provider\":\"GOOGLE\"}")
                .build());

        link(created, identity);

        if (!created.isEmailVerified()) {
            emailVerification.send(created, ipAddress);
        }
        return created;
    }

    private void link(User user, GoogleIdentity identity) {
        UserExternalIdentity link = new UserExternalIdentity(user.getId(),
                ExternalProvider.GOOGLE, identity.subject(), identity.email());
        link.setLastLoginAt(Instant.now());
        identities.save(link);

        authEvents.save(UserAuthEvent.builder()
                .userId(user.getId())
                .emailAttempted(identity.email())
                .eventType(AuthEventType.EXTERNAL_IDENTITY_LINKED)
                .outcome(AuthOutcome.SUCCESS)
                .metadata("{\"provider\":\"GOOGLE\"}")
                .build());
    }

    private void recordFailure(Long userId, String email, String ipAddress, String reason) {
        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .emailAttempted(email)
                .eventType(AuthEventType.LOGIN_FAILED)
                .outcome(AuthOutcome.FAILURE)
                .failureReason(reason)
                .ipAddress(ipAddress)
                .build());
    }
}

package com.exchange.bff.auth;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.bff.common.mail.Mailer;
import com.exchange.common.crypto.Sha256;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.email.UserEmailVerificationToken;
import com.exchange.user.email.UserEmailVerificationTokenRepository;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailVerificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationService.class);

    private static final Duration TTL = Duration.ofMinutes(15);

    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private static final int CODE_BOUND = 1_000_000;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final UserEmailVerificationTokenRepository tokens;
    private final UserAuthEventRepository authEvents;
    private final Mailer mailer;

    public EmailVerificationService(UserRepository users,
                                    UserEmailVerificationTokenRepository tokens,
                                    UserAuthEventRepository authEvents,
                                    Mailer mailer) {
        this.users = users;
        this.tokens = tokens;
        this.authEvents = authEvents;
        this.mailer = mailer;
    }

    @Transactional
    public void send(User user, String ipAddress) {
        if (user.isEmailVerified()) {
            return;
        }
        tokens.findByUserIdAndUsedAtIsNull(user.getId())
                .filter(existing -> existing.getCreatedAt() != null)
                .filter(existing -> existing.getCreatedAt()
                        .isAfter(Instant.now().minus(RESEND_COOLDOWN)))
                .ifPresent(existing -> {
                    throw new ApiException(BffHttpErrorCode.CODE_REQUESTED_TOO_SOON);
                });

        // One live code at a time, or a resend widens the guessing window instead of replacing it.
        tokens.deleteByUserIdAndUsedAtIsNull(user.getId());

        String code = String.format("%06d", RANDOM.nextInt(CODE_BOUND));
        tokens.save(new UserEmailVerificationToken(user.getId(), Sha256.of(code),
                user.getEmail(), Instant.now().plus(TTL)));

        mailer.send(user.getEmail(), "Your verification code", body(code));
        authEvents.save(UserAuthEvent.builder()
                .userId(user.getId())
                .emailAttempted(user.getEmail())
                .eventType(AuthEventType.EMAIL_VERIFICATION_SENT)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .build());
    }

    /**
     * Scoped to the session's user: a global lookup would let one account's six digits open another's.
     * {@code noRollbackFor} is load-bearing: a rollback on a wrong code would undo the attempt counter.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void verify(User user, String code, String ipAddress) {
        UserEmailVerificationToken pending = tokens
                .findByUserIdAndUsedAtIsNull(user.getId())
                .orElseThrow(() -> new ApiException(
                        BffHttpErrorCode.INVALID_VERIFICATION_CODE));

        if (!pending.isRedeemableFor(user.getEmail(), Instant.now())) {
            throw new ApiException(BffHttpErrorCode.INVALID_VERIFICATION_CODE);
        }

        if (!MessageDigest.isEqual(pending.getCodeHash(), Sha256.of(code))) {
            pending.recordFailedAttempt();
            tokens.save(pending);
            throw new ApiException(BffHttpErrorCode.INVALID_VERIFICATION_CODE);
        }

        pending.setUsedAt(Instant.now());
        tokens.save(pending);

        user.setEmailVerified(true);
        users.save(user);

        authEvents.save(UserAuthEvent.builder()
                .userId(user.getId())
                .emailAttempted(user.getEmail())
                .eventType(AuthEventType.EMAIL_VERIFIED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .build());
    }

    private String body(String code) {
        return "Your verification code is:\n\n    " + code
                + "\n\nEnter it to confirm your email address. It expires in "
                + TTL.toMinutes() + " minutes.\n\n"
                + "We will never send you a link to click or ask you for this code. "
                + "If you did not create an account, ignore this message.";
    }
}

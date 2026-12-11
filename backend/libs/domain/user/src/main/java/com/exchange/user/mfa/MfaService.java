package com.exchange.user.mfa;

import com.exchange.common.crypto.AesGcmCipher;
import com.exchange.common.crypto.Base32;
import com.exchange.common.crypto.Sha256;
import com.exchange.common.crypto.Totp;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.mfa.dto.TotpEnrolment;
import com.exchange.user.mfa.exception.MfaExceptions.InvalidMfaCodeException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaAlreadyEnabledException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaEnrolmentNotStartedException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaNotEnabledException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MfaService {

    private static final int RECOVERY_CODE_COUNT = 10;

    private static final int RECOVERY_CODE_BYTES = 10;

    private static final int DRIFT_STEPS = 1;

    private static final String KEY_ID = "v1";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserMfaMethodRepository methods;
    private final UserRepository users;
    private final UserMfaRecoveryCodeRepository recoveryCodes;
    private final UserAuthEventRepository authEvents;
    private final AesGcmCipher cipher;

    public MfaService(UserMfaMethodRepository methods,
                      UserRepository users,
                      UserMfaRecoveryCodeRepository recoveryCodes,
                      UserAuthEventRepository authEvents,
                      @Value("${MFA_ENCRYPTION_KEY}") String base64EncryptionKey) {
        this.methods = methods;
        this.users = users;
        this.recoveryCodes = recoveryCodes;
        this.authEvents = authEvents;
        this.cipher = new AesGcmCipher(Base64.getDecoder().decode(base64EncryptionKey));
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(Long userId) {
        return methods.existsByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(userId);
    }

    @Transactional
    public TotpEnrolment startTotpEnrolment(Long userId, String accountName, String issuer) {
        return startTotpEnrolment(userId, accountName, issuer, Totp.generateSecret());
    }

    /** Dev seeding only, so a known secret survives a database reset. Never call it from a request. */
    public TotpEnrolment startTotpEnrolment(Long userId, String accountName, String issuer, String secret) {
        if (isEnabled(userId)) {
            throw new MfaAlreadyEnabledException();
        }
        methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                        userId, MfaMethodType.TOTP)
                .ifPresent(pending -> {
                    pending.setRevokedAt(Instant.now());
                    methods.save(pending);
                });

        methods.save(UserMfaMethod.totp(userId, "Authenticator app",
                cipher.encrypt(secret.getBytes(StandardCharsets.UTF_8)), KEY_ID));

        return new TotpEnrolment(secret, Totp.provisioningUri(issuer, accountName, secret));
    }

    @Transactional
    public List<String> confirmTotpEnrolment(Long userId, String code, String ipAddress) {
        UserMfaMethod pending = methods
                .findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                        userId, MfaMethodType.TOTP)
                .orElseThrow(MfaEnrolmentNotStartedException::new);

        Instant now = Instant.now();
        OptionalLong matched = Totp.verify(decryptSecret(pending), code, now, DRIFT_STEPS);
        if (matched.isEmpty()) {
            record(userId, AuthEventType.MFA_CHALLENGE_FAILED, AuthOutcome.FAILURE, ipAddress);
            throw new InvalidMfaCodeException();
        }

        pending.setVerifiedAt(now);
        pending.setLastUsedAt(now);
        pending.setLastUsedStep(matched.getAsLong());
        methods.save(pending);

        // Same transaction: the trading gate reads user_users.mfa_enabled, and the two must never disagree.
        setMfaEnabled(userId, true);

        List<String> codes = issueRecoveryCodes(userId);
        record(userId, AuthEventType.MFA_ENABLED, AuthOutcome.SUCCESS, ipAddress);
        return codes;
    }

    @Transactional
    public void challenge(Long userId, String code, String ipAddress) {
        List<UserMfaMethod> active =
                methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(userId);
        if (active.isEmpty()) {
            throw new MfaNotEnabledException();
        }
        if (code == null || code.isBlank()) {
            record(userId, AuthEventType.MFA_CHALLENGE_FAILED, AuthOutcome.FAILURE, ipAddress);
            throw new InvalidMfaCodeException();
        }

        boolean passed = looksLikeTotp(code)
                ? consumeTotp(active, code)
                : consumeRecoveryCode(userId, code);

        record(userId,
                passed ? AuthEventType.MFA_CHALLENGE_SUCCEEDED : AuthEventType.MFA_CHALLENGE_FAILED,
                passed ? AuthOutcome.SUCCESS : AuthOutcome.FAILURE,
                ipAddress);
        if (!passed) {
            throw new InvalidMfaCodeException();
        }
    }

    @Transactional
    public void disable(Long userId, String code, String ipAddress) {
        challenge(userId, code, ipAddress);

        Instant now = Instant.now();
        for (UserMfaMethod method : methods.findByUserId(userId)) {
            if (method.getRevokedAt() == null) {
                method.setRevokedAt(now);
                methods.save(method);
            }
        }
        // Unused recovery codes are credentials for an account that no longer has 2FA.
        recoveryCodes.deleteByUserId(userId);
        setMfaEnabled(userId, false);
        record(userId, AuthEventType.MFA_DISABLED, AuthOutcome.SUCCESS, ipAddress);
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(Long userId, String code, String ipAddress) {
        challenge(userId, code, ipAddress);

        List<String> codes = issueRecoveryCodes(userId);
        record(userId, AuthEventType.MFA_RECOVERY_CODES_REISSUED, AuthOutcome.SUCCESS,
                ipAddress);
        return codes;
    }

    @Transactional(readOnly = true)
    public long remainingRecoveryCodes(Long userId) {
        return recoveryCodes.countByUserIdAndUsedAtIsNull(userId);
    }

    @Transactional(readOnly = true)
    public Optional<Instant> enabledAt(Long userId) {
        return methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(userId).stream()
                .map(UserMfaMethod::getVerifiedAt)
                .min(Comparator.naturalOrder());
    }

    /** {@code step <= lastUsedStep} is the replay guard: without it a used code works for up to 90 seconds. */
    private boolean consumeTotp(List<UserMfaMethod> active, String code) {
        Instant now = Instant.now();
        for (UserMfaMethod method : active) {
            if (method.getMethodType() != MfaMethodType.TOTP) {
                continue;
            }
            OptionalLong matched = Totp.verify(decryptSecret(method), code, now, DRIFT_STEPS);
            if (matched.isEmpty()) {
                continue;
            }
            Long spent = method.getLastUsedStep();
            if (spent != null && matched.getAsLong() <= spent) {
                return false;
            }
            method.setLastUsedAt(now);
            method.setLastUsedStep(matched.getAsLong());
            methods.save(method);
            return true;
        }
        return false;
    }

    private boolean consumeRecoveryCode(Long userId, String code) {
        Optional<UserMfaRecoveryCode> found =
                recoveryCodes.findByCodeHash(Sha256.of(normalise(code)));
        // The hash is globally unique, but the owner is still checked: only they may spend the code.
        if (found.isEmpty() || !found.get().getUserId().equals(userId) || found.get().isSpent()) {
            return false;
        }
        UserMfaRecoveryCode recovery = found.get();
        recovery.setUsedAt(Instant.now());
        recoveryCodes.save(recovery);
        return true;
    }

    private List<String> issueRecoveryCodes(Long userId) {
        recoveryCodes.deleteByUserId(userId);
        List<String> issued = new ArrayList<>(RECOVERY_CODE_COUNT);
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            byte[] entropy = new byte[RECOVERY_CODE_BYTES];
            RANDOM.nextBytes(entropy);
            String code = format(Base32.encode(entropy));
            issued.add(code);
            recoveryCodes.save(new UserMfaRecoveryCode(userId, Sha256.of(normalise(code))));
        }
        return issued;
    }

    private void setMfaEnabled(Long userId, boolean enabled) {
        User user = users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId));
        user.setMfaEnabled(enabled);
        users.save(user);
    }

    private String decryptSecret(UserMfaMethod method) {
        return new String(cipher.decrypt(method.getSecretEncrypted()), StandardCharsets.UTF_8);
    }

    private static boolean looksLikeTotp(String code) {
        return code.length() == 6 && code.chars().allMatch(Character::isDigit);
    }

    private static String normalise(String code) {
        return code.replace("-", "").replace(" ", "").toUpperCase(Locale.ROOT);
    }

    private static String format(String raw) {
        return raw.replaceAll("(.{4})(?=.)", "$1-");
    }

    private void record(Long userId, AuthEventType type, AuthOutcome outcome, String ipAddress) {
        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .eventType(type)
                .outcome(outcome)
                .ipAddress(ipAddress)
                .build());
    }
}

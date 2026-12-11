package com.exchange.user.mfa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.common.crypto.AesGcmCipher;
import com.exchange.common.crypto.Sha256;
import com.exchange.common.crypto.Totp;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.mfa.exception.MfaExceptions.InvalidMfaCodeException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaAlreadyEnabledException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaEnrolmentNotStartedException;
import com.exchange.user.mfa.exception.MfaExceptions.MfaNotEnabledException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MfaServiceTest {

    private static final long USER_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-09-07T12:00:00Z");

    private static final String KEY = Base64.getEncoder()
            .encodeToString(new byte[32]);

    @Mock
    private UserMfaMethodRepository methods;
    @Mock
    private UserRepository users;
    @Mock
    private UserMfaRecoveryCodeRepository recoveryCodes;
    @Mock
    private UserAuthEventRepository authEvents;

    private MfaService mfa;
    private User user;

    @BeforeEach
    void setUp() {
        mfa = new MfaService(methods, users, recoveryCodes, authEvents, KEY);
        user = new User("trader@example.com", "hash");
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    @Test
    @DisplayName("enrolment activates nothing until a code proves the authenticator works")
    void enrolmentIsInactiveUntilConfirmed() {
        when(methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                USER_ID, MfaMethodType.TOTP)).thenReturn(Optional.empty());

        mfa.startTotpEnrolment(USER_ID, "trader@example.com", "Exchange");

        verify(methods).save(argThat(m -> m.getVerifiedAt() == null));
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("starting again supersedes the pending enrolment")
    void secondEnrolmentRevokesThePendingOne() {
        UserMfaMethod pending = totpMethod("JBSWY3DPEHPK3PXP");
        when(methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                USER_ID, MfaMethodType.TOTP)).thenReturn(Optional.of(pending));

        mfa.startTotpEnrolment(USER_ID, "trader@example.com", "Exchange");

        assertThat(pending.getRevokedAt()).isNotNull();
    }

    @Test
    @DisplayName("cannot enrol over a working factor")
    void cannotEnrolWhenAlreadyEnabled() {
        when(methods.existsByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(true);

        assertThatThrownBy(() -> mfa.startTotpEnrolment(USER_ID, "a@b.c", "Exchange"))
                .isInstanceOf(MfaAlreadyEnabledException.class);
    }

    @Test
    @DisplayName("confirming with a wrong code activates nothing")
    void wrongConfirmationCodeActivatesNothing() {
        String secret = Totp.generateSecret();
        UserMfaMethod pending = totpMethod(secret);
        when(methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                USER_ID, MfaMethodType.TOTP)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> mfa.confirmTotpEnrolment(USER_ID, wrongCode(secret), "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);

        assertThat(pending.getVerifiedAt()).isNull();
        assertThat(user.isMfaEnabled()).isFalse();
        verify(recoveryCodes, never()).save(any());
    }

    @Test
    @DisplayName("confirming activates the factor, flips the read model, and issues codes")
    void confirmationActivatesAndIssuesRecoveryCodes() {
        String secret = Totp.generateSecret();
        UserMfaMethod pending = totpMethod(secret);
        when(methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                USER_ID, MfaMethodType.TOTP)).thenReturn(Optional.of(pending));

        List<String> codes = mfa.confirmTotpEnrolment(USER_ID,
                Totp.codeAt(secret, Instant.now()), "127.0.0.1");

        assertThat(pending.getVerifiedAt()).isNotNull();
        assertThat(user.isMfaEnabled()).isTrue();
        assertThat(codes).hasSize(10).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("confirming without an enrolment in progress is refused")
    void confirmingWithoutEnrolment() {
        when(methods.findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
                USER_ID, MfaMethodType.TOTP)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mfa.confirmTotpEnrolment(USER_ID, "123456", "127.0.0.1"))
                .isInstanceOf(MfaEnrolmentNotStartedException.class);
    }

    @Test
    @DisplayName("a TOTP code cannot be used twice")
    void totpCodeIsSingleUse() {
        String secret = Totp.generateSecret();
        UserMfaMethod active = activeTotp(secret);
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(active));
        String code = Totp.codeAt(secret, Instant.now());

        mfa.challenge(USER_ID, code, "127.0.0.1");

        assertThatThrownBy(() -> mfa.challenge(USER_ID, code, "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);
    }

    @Test
    @DisplayName("a recovery code works once and is then spent")
    void recoveryCodeIsSingleUse() {
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(activeTotp(Totp.generateSecret())));
        UserMfaRecoveryCode recovery = recoveryCode("ABCD-EFGH-IJKL-MNOP", USER_ID);
        when(recoveryCodes.findByCodeHash(any())).thenReturn(Optional.of(recovery));

        mfa.challenge(USER_ID, "ABCD-EFGH-IJKL-MNOP", "127.0.0.1");
        assertThat(recovery.getUsedAt()).isNotNull();

        assertThatThrownBy(() -> mfa.challenge(USER_ID, "ABCD-EFGH-IJKL-MNOP", "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);
    }

    @Test
    @DisplayName("a recovery code belonging to someone else is refused")
    void recoveryCodeIsScopedToItsOwner() {
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(activeTotp(Totp.generateSecret())));
        when(recoveryCodes.findByCodeHash(any()))
                .thenReturn(Optional.of(recoveryCode("ABCD-EFGH-IJKL-MNOP", 999L)));

        assertThatThrownBy(() -> mfa.challenge(USER_ID, "ABCD-EFGH-IJKL-MNOP", "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);
    }

    @Test
    @DisplayName("challenging an account with no factor is refused")
    void challengeWithoutAnyFactor() {
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of());

        assertThatThrownBy(() -> mfa.challenge(USER_ID, "123456", "127.0.0.1"))
                .isInstanceOf(MfaNotEnabledException.class);
    }

    @Test
    @DisplayName("a wrong code leaves the factor and the recovery codes untouched")
    void disableRefusesAWrongCode() {
        String secret = Totp.generateSecret();
        UserMfaMethod active = activeTotp(secret);
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(active));
        when(recoveryCodes.findByCodeHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mfa.disable(USER_ID, wrongCode(secret), "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);

        assertThat(active.getRevokedAt()).isNull();
        assertThat(user.isMfaEnabled()).isFalse();
        verify(recoveryCodes, never()).deleteByUserId(anyLong());
    }

    @Test
    @DisplayName("a correct code revokes every factor, clears recovery codes, and flips the flag")
    void disableWithACorrectCode() {
        String secret = Totp.generateSecret();
        UserMfaMethod active = activeTotp(secret);
        user.setMfaEnabled(true);
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(active));
        when(methods.findByUserId(USER_ID)).thenReturn(List.of(active));

        mfa.disable(USER_ID, Totp.codeAt(secret, Instant.now()), "127.0.0.1");

        assertThat(active.getRevokedAt()).isNotNull();
        assertThat(user.isMfaEnabled()).isFalse();
        verify(recoveryCodes).deleteByUserId(USER_ID);
    }

    @Test
    @DisplayName("a wrong code leaves the existing recovery codes in place")
    void regenerationRefusesAWrongCode() {
        String secret = Totp.generateSecret();
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(activeTotp(secret)));
        when(recoveryCodes.findByCodeHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mfa.regenerateRecoveryCodes(USER_ID, wrongCode(secret), "127.0.0.1"))
                .isInstanceOf(InvalidMfaCodeException.class);

        verify(recoveryCodes, never()).deleteByUserId(anyLong());
        verify(recoveryCodes, never()).save(any());
    }

    @Test
    @DisplayName("a correct code retires the old set and issues ten new ones")
    void regenerationReplacesTheWholeSet() {
        String secret = Totp.generateSecret();
        user.setMfaEnabled(true);
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(activeTotp(secret)));

        List<String> codes = mfa.regenerateRecoveryCodes(
                USER_ID, Totp.codeAt(secret, Instant.now()), "127.0.0.1");

        assertThat(codes).hasSize(10).doesNotHaveDuplicates();
        verify(recoveryCodes).deleteByUserId(USER_ID);
        verify(recoveryCodes, times(10)).save(any());
        assertThat(user.isMfaEnabled()).isTrue();
        verify(authEvents).save(anEventWhere(
                e -> e.getEventType() == AuthEventType.MFA_RECOVERY_CODES_REISSUED
                        && e.getOutcome() == AuthOutcome.SUCCESS));
    }

    @Test
    @DisplayName("the last recovery code can be spent to buy a fresh set")
    void aLastRecoveryCodeBuysTenMore() {
        when(methods.findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(activeTotp(Totp.generateSecret())));
        UserMfaRecoveryCode last = recoveryCode("ABCD-EFGH-IJKL-MNOP", USER_ID);
        when(recoveryCodes.findByCodeHash(any())).thenReturn(Optional.of(last));

        List<String> codes =
                mfa.regenerateRecoveryCodes(USER_ID, "ABCD-EFGH-IJKL-MNOP", "127.0.0.1");

        assertThat(codes).hasSize(10);
        assertThat(last.getUsedAt()).isNotNull();
        verify(recoveryCodes).deleteByUserId(USER_ID);
    }

    private static UserMfaMethod argThat(java.util.function.Predicate<UserMfaMethod> p) {
        return org.mockito.ArgumentMatchers.argThat(p::test);
    }

    private static String wrongCode(String secret) {
        Instant now = Instant.now();
        Set<String> near = new HashSet<>();
        for (int step = -3; step <= 3; step++) {
            near.add(Totp.codeAt(secret, now.plusSeconds(30L * step)));
        }
        return IntStream.range(0, 8).mapToObj(i -> String.format("%06d", i))
                .filter(code -> !near.contains(code)).findFirst().orElseThrow();
    }

    private UserMfaMethod totpMethod(String secret) {
        return UserMfaMethod.totp(USER_ID, "Authenticator app",
                new AesGcmCipher(Base64.getDecoder().decode(KEY))
                        .encrypt(secret.getBytes(StandardCharsets.UTF_8)),
                "v1");
    }

    private UserMfaMethod activeTotp(String secret) {
        UserMfaMethod method = totpMethod(secret);
        method.setVerifiedAt(NOW);
        return method;
    }

    private static UserAuthEvent anEventWhere(
            java.util.function.Predicate<UserAuthEvent> p) {
        return org.mockito.ArgumentMatchers.argThat(p::test);
    }

    private static UserMfaRecoveryCode recoveryCode(String code, long ownerId) {
        return new UserMfaRecoveryCode(ownerId,
                Sha256.of(code.replace("-", "").toUpperCase(java.util.Locale.ROOT)));
    }
}

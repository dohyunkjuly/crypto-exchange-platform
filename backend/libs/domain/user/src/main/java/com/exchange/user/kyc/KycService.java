package com.exchange.user.kyc;

import com.exchange.user.identity.User;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.identity.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import com.exchange.user.eligibility.exception.EligibilityExceptions.EmailNotVerifiedException;
import com.exchange.user.kyc.exception.KycExceptions.KycAlreadyVerifiedException;
import java.time.LocalDate;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only writer of a verification level: the profile and the gate's read model on user_users move together. */
@Service
public class KycService {

    private static final int MAX_FAILURE_REASON = 64;

    private final UserKycProfileRepository profiles;
    private final UserRepository users;
    private final UserAuthEventRepository authEvents;
    private final ApplicationEventPublisher events;

    public KycService(UserKycProfileRepository profiles, UserRepository users,
                      UserAuthEventRepository authEvents, ApplicationEventPublisher events) {
        this.profiles = profiles;
        this.users = users;
        this.authEvents = authEvents;
        this.events = events;
    }

    @Transactional
    public void submit(Long userId, String legalFirstName, String legalLastName,
                       LocalDate dateOfBirth, String nationality, String residenceCountry,
                       String ipAddress) {
        User user = users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId));
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }
        UserKycProfile profile = profiles.findByUserId(userId)
                .orElseGet(() -> new UserKycProfile(userId));
        if (profile.isVerified(Instant.now())) {
            throw new KycAlreadyVerifiedException();
        }

        profile.setLegalFirstName(legalFirstName);
        profile.setLegalLastName(legalLastName);
        profile.setDateOfBirth(dateOfBirth);
        profile.setNationality(nationality);
        profile.setResidenceCountry(residenceCountry);
        profile.setStatus(KycStatus.PENDING);
        profile.setSubmittedAt(Instant.now());
        profile.setRejectionReason(null);
        profiles.save(profile);

        // The submitted values are not in the event: an audit log is read far more widely than the profile table.
        record(userId, AuthEventType.KYC_SUBMITTED, AuthOutcome.SUCCESS, ipAddress, null, null);

        events.publishEvent(new KycSubmittedEvent(userId));
    }

    private void record(Long userId, AuthEventType type, AuthOutcome outcome,
                        String ipAddress, String failureReason, String metadata) {
        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .eventType(type)
                .outcome(outcome)
                .ipAddress(ipAddress)
                .failureReason(failureReason)
                .metadata(metadata)
                .build());
    }

    /** Safe unescaped only because both values are machine-generated. */
    private static String approvalMetadata(KycLevel level, Instant expiresAt) {
        return "{\"level\":\"" + level.name() + "\",\"expiresAt\":"
                + (expiresAt == null ? "null" : "\"" + expiresAt + "\"") + "}";
    }

    private static String truncate(String reason) {
        if (reason == null || reason.length() <= MAX_FAILURE_REASON) {
            return reason;
        }
        return reason.substring(0, MAX_FAILURE_REASON);
    }

    @Transactional(readOnly = true)
    public UserKycProfile statusOf(Long userId) {
        return profiles.findByUserId(userId).orElseGet(() -> new UserKycProfile(userId));
    }

    @Transactional
    public void approve(Long userId, KycLevel level, Instant expiresAt) {
        UserKycProfile profile = profiles.findByUserId(userId)
                .orElseGet(() -> new UserKycProfile(userId));
        profile.setStatus(KycStatus.APPROVED);
        profile.setLevel(level);
        profile.setReviewedAt(Instant.now());
        profile.setExpiresAt(expiresAt);
        profile.setRejectionReason(null);
        profiles.save(profile);

        User user = users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId));
        user.setKycLevel(level);
        user.setKycVerifiedUntil(expiresAt);
        users.save(user);

        record(userId, AuthEventType.KYC_APPROVED, AuthOutcome.SUCCESS, null, null,
                approvalMetadata(level, expiresAt));
    }

    @Transactional
    public void reject(Long userId, String reason) {
        UserKycProfile profile = profiles.findByUserId(userId)
                .orElseGet(() -> new UserKycProfile(userId));
        profile.setStatus(KycStatus.REJECTED);
        profile.setLevel(KycLevel.NONE);
        profile.setReviewedAt(Instant.now());
        profile.setRejectionReason(reason);
        profiles.save(profile);

        User user = users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId));
        user.setKycLevel(KycLevel.NONE);
        user.setKycVerifiedUntil(null);
        users.save(user);

        record(userId, AuthEventType.KYC_REJECTED, AuthOutcome.FAILURE, null,
                truncate(reason), null);
    }
}

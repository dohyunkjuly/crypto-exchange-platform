package com.exchange.user.email;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "user_email_verification_tokens")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserEmailVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private byte[] codeHash;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    public static final int MAX_ATTEMPTS = 5;

    public UserEmailVerificationToken(Long userId, byte[] codeHash, String email,
                                      Instant expiresAt) {
        this.userId = userId;
        this.codeHash = codeHash;
        this.email = email;
        this.expiresAt = expiresAt;
    }

    /** The address check stops a code for one address verifying another the account changed to. */
    public boolean isRedeemableFor(String currentEmail, Instant now) {
        return usedAt == null
                && attempts < MAX_ATTEMPTS
                && expiresAt.isAfter(now)
                && email.equalsIgnoreCase(currentEmail);
    }

    public void recordFailedAttempt() {
        attempts++;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserEmailVerificationToken other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

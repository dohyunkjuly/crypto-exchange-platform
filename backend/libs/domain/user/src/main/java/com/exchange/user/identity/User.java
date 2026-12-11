package com.exchange.user.identity;

import com.exchange.user.kyc.KycLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "user_users")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @RandomUid
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(nullable = false)
    private boolean emailVerified = false;

    @Column(length = 255)
    private String passwordHash;

    @Column(length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(length = 255)
    private String frozenReason;

    @Column(nullable = false)
    private boolean frozenWithMaster = false;

    private Instant tradingSuspendedAt;

    @Column(length = 255)
    private String tradingSuspendedReason;

    /** The gate's read model, written only by KycService and MfaService: drift is someone trading who should not. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private KycLevel kycLevel = KycLevel.NONE;

    private Instant kycVerifiedUntil;

    @Column(nullable = false)
    private boolean mfaEnabled = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserType type = UserType.PRIMARY;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SubPurpose subPurpose = SubPurpose.STANDARD;

    private Long parentUserId;

    private Long tradeGroupId;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    public boolean canLogIn() {
        return status == UserStatus.ACTIVE && type == UserType.PRIMARY;
    }

    public User(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
    }

    // Hand-written: a field-derived hashCode would change on save, when a new entity gets its id.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof User other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }

    public boolean isTradingSuspended() {
        return tradingSuspendedAt != null;
    }
}

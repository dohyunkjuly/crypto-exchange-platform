package com.exchange.copy.leader;

import com.exchange.copy.settings.CopySettings;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "copy_leaders")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyLeader implements Persistable<UUID> {

    @Id
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long userId;

    private Long leadUserId;

    @Column(nullable = false, length = 40)
    private String displayName;

    @Column(length = 500)
    private String bio;

    @Column(nullable = false)
    private boolean showPortfolio = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private LeaderStatus status = LeaderStatus.ACTIVE;

    private Integer profitShareBps;

    public int profitShareBps(CopySettings settings) {
        return profitShareBps != null ? profitShareBps : settings.getProfitShareBps();
    }

    private Long reviewedBy;

    private Instant reviewedAt;

    @Column(length = 255)
    private String reviewReason;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean isNew = false;

    public CopyLeader(UUID id, Long userId, String displayName, String bio) {
        this.id = id;
        this.userId = userId;
        this.displayName = displayName;
        this.bio = bio;
        this.isNew = true;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CopyLeader other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

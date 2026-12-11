package com.exchange.copy.follow;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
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
@Table(name = "copy_follows")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyFollow implements Persistable<UUID> {

    public static final int DEFAULT_SLIPPAGE_CAP_BPS = 50;
    public static final int MIN_SLIPPAGE_CAP_BPS = 10;
    public static final int MAX_SLIPPAGE_CAP_BPS = 500;

    @Id
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private UUID leaderId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long userId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long copyUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Setter(AccessLevel.NONE)
    private CopyMode mode;

    private Long amountPerOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private FollowStatus status = FollowStatus.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private CloseReason closeReason;

    private Instant closedAt;

    @Column(nullable = false)
    private int failuresInRow;

    @Column(nullable = false)
    private long realizedProfit;

    /** The leader's part of {@link #realizedProfit}, frozen when the follower started: never changes afterwards. */
    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private int profitShareBps;

    @Column(nullable = false)
    private int slippageCapBps = DEFAULT_SLIPPAGE_CAP_BPS;

    /** What the leader has been paid of {@link #realizedProfit}. Only ever grows. */
    @Column(nullable = false)
    private long sharedProfit;

    @Version
    @Setter(AccessLevel.NONE)
    private long version;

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

    public CopyFollow(UUID id, UUID leaderId, Long userId, Long copyUserId, CopyMode mode, Long amountPerOrder,
                      int profitShareBps) {
        this.id = id;
        this.leaderId = leaderId;
        this.userId = userId;
        this.copyUserId = copyUserId;
        this.mode = mode;
        this.amountPerOrder = amountPerOrder;
        this.profitShareBps = profitShareBps;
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
        if (!(o instanceof CopyFollow other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

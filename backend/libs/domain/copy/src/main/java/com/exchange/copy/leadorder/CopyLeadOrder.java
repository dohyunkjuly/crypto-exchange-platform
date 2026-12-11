package com.exchange.copy.leadorder;

import com.exchange.spot.order.Side;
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
@Table(name = "copy_lead_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyLeadOrder implements Persistable<UUID> {

    /** All of it: a fraction is scaled by 1e8, like money. */
    public static final long WHOLE = 100_000_000L;

    @Id
    private UUID orderId;

    @Column(nullable = false)
    private UUID leaderId;

    @Column(nullable = false)
    private Long symbolId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private Side side;

    @Column(nullable = false)
    @Setter
    private long fraction;

    @Column(nullable = false)
    @Setter
    private long amount;

    @Column(nullable = false)
    @Setter
    private long quantity;

    @Column(nullable = false)
    private long filledQuantity;

    @Column(nullable = false)
    private long filledQuoteQuantity;

    /** The last trade counted. Only a later one is added, so a redelivered trade is not counted twice. */
    @Column(nullable = false)
    private long lastSequence;

    @Setter
    private Instant copiedAt;

    @Generated(event = EventType.INSERT)
    private Instant createdAt;

    @Transient
    @Getter(AccessLevel.NONE)
    private boolean isNew = false;

    public CopyLeadOrder(UUID orderId, UUID leaderId, Long symbolId, Side side, long fraction, long amount,
                         long quantity) {
        this.orderId = orderId;
        this.leaderId = leaderId;
        this.symbolId = symbolId;
        this.side = side;
        this.fraction = fraction;
        this.amount = amount;
        this.quantity = quantity;
        this.isNew = true;
    }

    /** Coverage, not a trade's status, marks the last fill: every trade of a taker carries the final status. */
    public boolean isFilled() {
        return quantity > 0 ? filledQuantity >= quantity : filledQuoteQuantity >= amount;
    }

    public boolean addFill(long sequence, long quantity, long quoteQuantity) {
        if (sequence <= lastSequence) {
            return false;
        }
        lastSequence = sequence;
        filledQuantity += quantity;
        filledQuoteQuantity += quoteQuantity;
        return true;
    }

    public long filledAmount() {
        return side == Side.BUY ? filledQuoteQuantity : filledQuantity;
    }

    @jakarta.persistence.PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() {
        return orderId;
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
        if (!(o instanceof CopyLeadOrder other)) {
            return false;
        }
        return orderId != null && orderId.equals(other.orderId);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

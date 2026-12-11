package com.exchange.spot.order;

import com.exchange.common.money.Money;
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

/** Fee rates are stamped at acceptance; fills charge the stamped rate and never read the fee tables. */
@Entity
@Table(name = "spot_orders")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpotOrder implements Persistable<UUID> {

    @Id
    @Setter(AccessLevel.NONE)
    private UUID id;

    @Column(length = 64)
    @Setter(AccessLevel.NONE)
    private String clientOrderId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long userId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long symbolId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    @Setter(AccessLevel.NONE)
    private Side side;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Setter(AccessLevel.NONE)
    private OrderType orderType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    @Setter(AccessLevel.NONE)
    private TimeInForce timeInForce;

    /** All scaled by 1e8. */
    @Setter(AccessLevel.NONE)
    private Long price;

    @Setter(AccessLevel.NONE)
    private Long stopPrice;

    @Setter(AccessLevel.NONE)
    private Integer trailingDeltaBps;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private long quantity;

    @Setter(AccessLevel.NONE)
    private Long quoteOrderQty;

    /** Only {@link #applyFill} moves it; in the database, only {@code SpotOrderRepository.applyFillAtomically}. */
    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private long filledQuantity;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private long cumulativeQuoteQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private OrderStatus status = OrderStatus.NEW;

    @Column(length = 64)
    private String rejectReason;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private int makerFeeBps;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private int takerFeeBps;

    private Instant expiresAt;

    @Column(nullable = false)
    private boolean amendPending = false;

    @Version
    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private long version;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    @Transient
    private boolean isNew = false;

    public SpotOrder(UUID id, Long userId, Long symbolId, Side side, OrderType orderType,
                     TimeInForce timeInForce, Long price, Long stopPrice, long quantity,
                     Long quoteOrderQty, int makerFeeBps, int takerFeeBps,
                     String clientOrderId, Integer trailingDeltaBps) {
        this.id = id;
        this.userId = userId;
        this.symbolId = symbolId;
        this.side = side;
        this.orderType = orderType;
        this.timeInForce = timeInForce;
        this.price = price;
        this.stopPrice = stopPrice;
        this.quantity = quantity;
        this.quoteOrderQty = quoteOrderQty;
        this.makerFeeBps = makerFeeBps;
        this.takerFeeBps = takerFeeBps;
        this.clientOrderId = clientOrderId;
        this.trailingDeltaBps = trailingDeltaBps;
        this.isNew = true;
    }

    public long remainingQuantity() {
        return quantity - filledQuantity;
    }

    public void applyAmend(Long newPrice, Long newStopPrice, Long newQuantity) {
        if (newPrice != null) {
            price = newPrice;
        }
        if (newStopPrice != null) {
            stopPrice = newStopPrice;
        }
        if (newQuantity != null) {
            if (quoteOrderQty != null) {
                quoteOrderQty = newQuantity;
            } else {
                quantity = newQuantity;
            }
        }
        amendPending = false;
    }

    public long averageFillPrice() {
        return filledQuantity == 0 ? 0 : Money.divide(cumulativeQuoteQuantity, filledQuantity);
    }

    /** Rejects overfill rather than clamping: a fill beyond what was ordered is money created from nothing. */
    public void applyFill(long fillQuantity, long fillQuoteQuantity) {
        if (fillQuantity <= 0) {
            throw new IllegalArgumentException("fill quantity must be positive");
        }
        if (quoteOrderQty != null) {
            long remainingQuoteBudget = quoteOrderQty - cumulativeQuoteQuantity;
            if (fillQuoteQuantity > remainingQuoteBudget) {
                throw new IllegalStateException(
                        "fill of " + fillQuoteQuantity + " exceeds remaining quote budget "
                                + remainingQuoteBudget + " on order " + id);
            }
        } else if (fillQuantity > remainingQuantity()) {
            throw new IllegalStateException(
                    "fill of " + fillQuantity + " exceeds remaining " + remainingQuantity()
                            + " on order " + id);
        }
        filledQuantity += fillQuantity;
        cumulativeQuoteQuantity += fillQuoteQuantity;
        status = filledQuantity == quantity ? OrderStatus.FILLED : OrderStatus.PARTIALLY_FILLED;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public void markNotNew() {
        this.isNew = false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SpotOrder other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

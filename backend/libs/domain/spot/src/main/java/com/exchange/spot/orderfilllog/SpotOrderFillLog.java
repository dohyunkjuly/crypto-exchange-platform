package com.exchange.spot.orderfilllog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "spot_order_fill_log")
@Getter
@IdClass(SpotOrderFillLog.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpotOrderFillLog implements Persistable<SpotOrderFillLog.Key> {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Id
    @Column(name = "trade_id")
    private UUID tradeId;

    private Instant createdAt;

    @Transient
    private boolean isNew = false;

    public SpotOrderFillLog(UUID orderId, UUID tradeId) {
        this.orderId = orderId;
        this.tradeId = tradeId;
        this.createdAt = Instant.now();
        this.isNew = true;
    }

    @Override
    public Key getId() {
        return new Key(orderId, tradeId);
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
        if (!(o instanceof SpotOrderFillLog other)) {
            return false;
        }
        return orderId != null && orderId.equals(other.orderId)
                && tradeId != null && tradeId.equals(other.tradeId);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }

    public static class Key implements Serializable {
        private UUID orderId;
        private UUID tradeId;

        public Key() {
        }

        public Key(UUID orderId, UUID tradeId) {
            this.orderId = orderId;
            this.tradeId = tradeId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Key other)) {
                return false;
            }
            return Objects.equals(orderId, other.orderId) && Objects.equals(tradeId, other.tradeId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(orderId, tradeId);
        }
    }
}

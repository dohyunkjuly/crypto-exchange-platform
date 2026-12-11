package com.exchange.copy.stats;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "copy_leader_snapshots")
@IdClass(CopyLeaderSnapshot.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyLeaderSnapshot {

    @Id
    private UUID leaderId;

    @Id
    private LocalDate day;

    @Column(nullable = false)
    private long equity;

    @Column(nullable = false)
    private long netTransfers;

    @Column(nullable = false)
    private Instant takenAt;

    public CopyLeaderSnapshot(UUID leaderId, LocalDate day, long equity, long netTransfers, Instant takenAt) {
        this.leaderId = leaderId;
        this.day = day;
        this.equity = equity;
        this.netTransfers = netTransfers;
        this.takenAt = takenAt;
    }

    public static class Key implements Serializable {
        private UUID leaderId;
        private LocalDate day;

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Key other)) {
                return false;
            }
            return Objects.equals(leaderId, other.leaderId) && Objects.equals(day, other.day);
        }

        @Override
        public int hashCode() {
            return Objects.hash(leaderId, day);
        }
    }
}

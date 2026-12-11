package com.exchange.wallet.ledger;

import com.exchange.common.id.Ulid;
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
import org.springframework.data.domain.Persistable;

/** Append-only. The unique {@code idempotencyKey} makes a redelivered trade's second insert fail, not invent money. */
@Entity
@Table(name = "wallet_ledger_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Long assetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private LedgerEntryType entryType;

    /** Signed and scaled by 1e8. Positive credits the user, negative debits them. */
    @Column(nullable = false)
    private long amount;

    @Column(nullable = false)
    private long balanceAfter;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ReferenceType referenceType;

    @Column(length = 64)
    private String referenceId;

    @Column(nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    private Instant createdAt;

    @Transient
    private boolean isNew = false;

    public LedgerEntry(Long userId, Long assetId, LedgerEntryType entryType,
                       long amount, long balanceAfter,
                       ReferenceType referenceType, String referenceId,
                       String idempotencyKey) {
        if (amount == 0) {
            throw new IllegalArgumentException("a ledger entry of zero records nothing");
        }
        this.id = Ulid.randomUuid();
        this.userId = userId;
        this.assetId = assetId;
        this.entryType = entryType;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = Instant.now();
        this.isNew = true;
    }

    @Override
    public UUID getId() {
        return id;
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
        if (!(o instanceof LedgerEntry other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

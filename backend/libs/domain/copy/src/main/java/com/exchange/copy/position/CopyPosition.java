package com.exchange.copy.position;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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

/** Updated from {@code spot_trades}, never on a fill. */
@Entity
@Table(name = "copy_positions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyPosition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private UUID followId;

    @Column(nullable = false)
    private Long assetId;

    @Column(nullable = false)
    @Setter
    private long quantity;

    @Column(nullable = false)
    @Setter
    private long cost;

    @Column(nullable = false)
    @Setter
    private long lastSequence;

    @Version
    private long version;

    @Generated(event = EventType.INSERT)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    private Instant updatedAt;

    public CopyPosition(UUID followId, Long assetId) {
        this.followId = followId;
        this.assetId = assetId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CopyPosition other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

package com.exchange.spot.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/** Holds the serialized command: a re-send must carry the same {@code command_id}. */
@Entity
@Table(name = "spot_command_outbox")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpotCommandOutbox implements Persistable<UUID> {

    @Id
    private UUID id;

    private String symbol;

    private int commandPartition;

    private UUID orderId;

    private Long userId;

    @Column(name = "payload")
    private byte[] payload;

    private Instant createdAt;

    private Instant publishedAt;

    @Transient
    private boolean isNew = false;

    @Transient
    private boolean behindAnother = false;

    public SpotCommandOutbox(UUID commandId, String symbol, int commandPartition, UUID orderId,
                             Long userId, byte[] payload) {
        this.id = commandId;
        this.symbol = symbol;
        this.commandPartition = commandPartition;
        this.orderId = orderId;
        this.userId = userId;
        this.payload = payload;
        this.createdAt = Instant.now();
        this.isNew = true;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    void markBehindAnother() {
        this.behindAnother = true;
    }
}

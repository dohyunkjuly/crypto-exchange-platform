package com.exchange.spot.symbol;

import com.exchange.common.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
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
@Table(name = "spot_symbols")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpotSymbol {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    @Setter(AccessLevel.NONE)
    private String symbol;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long baseAssetId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long quoteAssetId;

    /** Fixed at listing: a move strands the book (docs/reference/command-partition.md). */
    @Column(nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private int commandPartition;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SymbolStatus status = SymbolStatus.PRE_TRADING;

    /** All scaled by 1e8. Tick and step are fixed at listing: resting orders and client rounding rely on them. */
    @Column(nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private long priceTick;

    /** Comma-separated 1e8 values. Null: derived from {@link #priceTick}. */
    @Column(length = 255)
    private String depthGroupings;

    @Column(nullable = false, updatable = false)
    @Setter(AccessLevel.NONE)
    private long qtyStep;

    @Column(nullable = false)
    private long minQty;

    @Column(nullable = false)
    private long maxQty;

    private Long marketMinQty;

    private Long marketMaxQty;

    private Long marketQtyStep;

    @Column(nullable = false)
    private long minNotional;

    private Long maxNotional;

    private Long minQuoteQty;

    private Long maxQuoteQty;

    private Integer priceBandBps;

    @Column(nullable = false)
    private int maxOpenOrders = 200;

    @Column(nullable = false)
    private int maxOpenConditionalOrders = 50;

    @Column(nullable = false)
    private boolean marketOrdersEnabled = true;

    @Column(nullable = false)
    private boolean stopOrdersEnabled = false;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    public SpotSymbol(String symbol, Long baseAssetId, Long quoteAssetId,
                      long priceTick, long qtyStep, long minQty, long maxQty, long minNotional,
                      int commandPartition) {
        this.symbol = symbol;
        this.commandPartition = commandPartition;
        this.baseAssetId = baseAssetId;
        this.quoteAssetId = quoteAssetId;
        this.priceTick = priceTick;
        this.qtyStep = qtyStep;
        this.minQty = minQty;
        this.maxQty = maxQty;
        this.minNotional = minNotional;
    }

    public boolean acceptsNewOrders() {
        return status == SymbolStatus.TRADING;
    }

    public boolean isPriceOnTick(long price) {
        return price > 0 && price % priceTick == 0;
    }

    public boolean isQuantityOnStep(long quantity) {
        return quantity >= minQty && quantity <= maxQty && quantity % qtyStep == 0;
    }

    public boolean isValidQuantity(boolean isMarketOrder, long quantity) {
        if (!isMarketOrder) {
            return isQuantityOnStep(quantity);
        }
        long min = marketMinQty != null ? marketMinQty : minQty;
        long max = marketMaxQty != null ? marketMaxQty : maxQty;
        long step = marketQtyStep != null ? marketQtyStep : qtyStep;
        return quantity >= min && quantity <= max && quantity % step == 0;
    }

    public boolean isValidQuoteQuantity(long quoteQuantity) {
        if (quoteQuantity <= 0) {
            return false;
        }
        if (minQuoteQty != null && quoteQuantity < minQuoteQty) {
            return false;
        }
        return maxQuoteQty == null || quoteQuantity <= maxQuoteQty;
    }

    public long notionalOf(long price, long quantity) {
        return Money.multiply(price, quantity);
    }

    public boolean meetsNotional(long price, long quantity) {
        long notional = notionalOf(price, quantity);
        return notional >= minNotional && (maxNotional == null || notional <= maxNotional);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SpotSymbol other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

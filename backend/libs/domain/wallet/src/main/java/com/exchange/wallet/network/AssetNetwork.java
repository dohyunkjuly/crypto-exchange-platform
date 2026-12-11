package com.exchange.wallet.network;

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
@Table(name = "wallet_asset_networks")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AssetNetwork {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long assetId;

    @Column(nullable = false)
    @Setter(AccessLevel.NONE)
    private Long networkId;

    @Column(length = 128)
    private String contractAddress;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private TokenStandard tokenStandard;

    /** What the chain uses: 18 for ETH, 6 for USDT. The conversion factor to 1e8 on the deposit path. */
    @Column(nullable = false)
    private int chainDecimals;

    @Column(nullable = false)
    private long minDeposit;

    @Column(nullable = false)
    private long minWithdrawal;

    @Column(nullable = false)
    private long withdrawalFee;

    @Column(nullable = false)
    private int requiredConfirmations;

    @Column(length = 255)
    private String addressRegex;

    @Column(nullable = false)
    private boolean requiresMemo = false;

    @Column(nullable = false)
    private boolean depositEnabled = false;

    @Column(nullable = false)
    private boolean withdrawalEnabled = false;

    @Generated(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Setter(AccessLevel.NONE)
    private Instant updatedAt;

    public AssetNetwork(Long assetId, Long networkId, int chainDecimals, int requiredConfirmations) {
        this.assetId = assetId;
        this.networkId = networkId;
        this.chainDecimals = chainDecimals;
        this.requiredConfirmations = requiredConfirmations;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AssetNetwork other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}

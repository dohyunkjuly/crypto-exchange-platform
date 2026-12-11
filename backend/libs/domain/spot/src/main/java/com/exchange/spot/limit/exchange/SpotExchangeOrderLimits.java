package com.exchange.spot.limit.exchange;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

@Entity
@Table(name = "spot_exchange_order_limits")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SpotExchangeOrderLimits {

    public static final int SINGLETON_ID = 1;

    @Id
    @Column(columnDefinition = "TINYINT UNSIGNED")
    private Integer id;

    @Column(nullable = false)
    private int maxNumOrders;

    @Column(nullable = false)
    private int maxNumAlgoOrders;

    @Generated(event = EventType.INSERT)
    private Instant createdAt;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    private Instant updatedAt;
}

package com.exchange.spot.order.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.contracts.spot.v1.OrderAccepted;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.Side;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class OrderViewTest {

    private static final long ONE = 100_000_000L;

    @Test
    void aQuoteSizedStopReportsItsBudgetNotAQuantity() {
        OrderAccepted accepted = OrderAccepted.newBuilder()
                .setSide(com.exchange.contracts.spot.v1.Side.SIDE_BUY)
                .setOrderType(com.exchange.contracts.spot.v1.OrderType.ORDER_TYPE_STOP_LOSS)
                .setStopPrice(70_000 * ONE).setQuantity(500 * ONE).setQuoteOrderQty(500 * ONE)
                .setTrailingDeltaBps(150).setPendingTrigger(true).build();
        OrderView view = OrderView.accepted("id", "BTCUSDT", accepted, "PENDING_TRIGGER", Instant.EPOCH);
        assertThat(view.quantity()).isNull();
        assertThat(view.remainingQuantity()).isNull();
        assertThat(view.quoteOrderQty()).isEqualTo("500");
        assertThat(view.trailingDeltaBps()).isEqualTo(150);
        assertThat(view.price()).isNull();
        assertThat(view.timeInForce()).isNull();
    }

    @Test
    void aStopLossGuardsAgainstTheMoveThatHurtsThePosition() {
        assertThat(OrderView.triggerDirection(OrderType.STOP_LOSS, Side.SELL)).isEqualTo("FALL");
        assertThat(OrderView.triggerDirection(OrderType.STOP_LOSS_LIMIT, Side.SELL)).isEqualTo("FALL");
        assertThat(OrderView.triggerDirection(OrderType.STOP_LOSS, Side.BUY)).isEqualTo("RISE");
        assertThat(OrderView.triggerDirection(OrderType.STOP_LOSS_LIMIT, Side.BUY)).isEqualTo("RISE");
    }

    @Test
    void aTakeProfitWaitsForTheMoveThatHelpsIt() {
        assertThat(OrderView.triggerDirection(OrderType.TAKE_PROFIT, Side.SELL)).isEqualTo("RISE");
        assertThat(OrderView.triggerDirection(OrderType.TAKE_PROFIT_LIMIT, Side.SELL)).isEqualTo("RISE");
        assertThat(OrderView.triggerDirection(OrderType.TAKE_PROFIT, Side.BUY)).isEqualTo("FALL");
        assertThat(OrderView.triggerDirection(OrderType.TAKE_PROFIT_LIMIT, Side.BUY)).isEqualTo("FALL");
    }
}

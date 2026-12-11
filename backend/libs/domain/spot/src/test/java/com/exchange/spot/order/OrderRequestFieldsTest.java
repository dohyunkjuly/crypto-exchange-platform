package com.exchange.spot.order;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exchange.spot.order.exception.OrderExceptions.InvalidOrderTypeException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidSelfTradePreventionModeException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidSideException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidTimeInForceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OrderRequestFieldsTest {

    @Test
    @DisplayName("an unknown value gets that field's own exception")
    void unknown_values_throw_their_field_exception() {
        assertThatThrownBy(() -> OrderRequestFields.side("FOO")).isInstanceOf(InvalidSideException.class);
        assertThatThrownBy(() -> OrderRequestFields.orderType("FOO")).isInstanceOf(InvalidOrderTypeException.class);
        assertThatThrownBy(() -> OrderRequestFields.timeInForce("FOO")).isInstanceOf(InvalidTimeInForceException.class);
        assertThatThrownBy(() -> OrderRequestFields.selfTradePreventionMode("FOO"))
                .isInstanceOf(InvalidSelfTradePreventionModeException.class);
    }

    @Test
    @DisplayName("only the three short names are self-trade prevention modes")
    void non_modes_are_refused() {
        for (String value : new String[] {"NONE", "UNSPECIFIED", "UNRECOGNIZED", "expire_maker",
                "SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER"}) {
            assertThatThrownBy(() -> OrderRequestFields.selfTradePreventionMode(value))
                    .as(value).isInstanceOf(InvalidSelfTradePreventionModeException.class);
        }
    }
}

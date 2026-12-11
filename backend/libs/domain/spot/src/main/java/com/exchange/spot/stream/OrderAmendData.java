package com.exchange.spot.stream;

import com.exchange.contracts.spot.v1.OrderAmendRejected;
import com.exchange.contracts.spot.v1.OrderAmended;

public record OrderAmendData(String rejectReason, String price, String stopPrice, String quantity) {

    static OrderAmendData of(OrderAmended amended) {
        return new OrderAmendData(null,
                amended.hasNewPrice() ? OrderUpdateData.decimalOrNull(amended.getNewPrice()) : null,
                amended.hasNewStopPrice() ? OrderUpdateData.decimalOrNull(amended.getNewStopPrice()) : null,
                OrderUpdateData.decimalOrNull(amended.getNewQuantity()));
    }

    static OrderAmendData of(OrderAmendRejected rejected) {
        return new OrderAmendData(rejected.getReason().name(), null, null, null);
    }
}

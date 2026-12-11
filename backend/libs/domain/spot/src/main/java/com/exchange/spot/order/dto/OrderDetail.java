package com.exchange.spot.order.dto;

import com.exchange.spot.order.SpotOrder;

public record OrderDetail(SpotOrder order, String symbol) {
}

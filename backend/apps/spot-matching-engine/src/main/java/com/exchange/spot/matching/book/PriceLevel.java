package com.exchange.spot.matching.book;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

final class PriceLevel {

    private final long price;
    private final Map<UUID, Order> orders = new LinkedHashMap<>();
    private long totalQuantity;

    PriceLevel(long price) {
        this.price = price;
    }

    long price() {
        return price;
    }

    long totalQuantity() {
        return totalQuantity;
    }

    int orderCount() {
        return orders.size();
    }

    boolean isEmpty() {
        return orders.isEmpty();
    }

    void add(Order order) {
        orders.put(order.id(), order);
        totalQuantity += order.remaining();
    }

    Order remove(UUID orderId) {
        Order removed = orders.remove(orderId);
        if (removed != null) {
            totalQuantity -= removed.remaining();
        }
        return removed;
    }

    void reduceTotal(long amount) {
        totalQuantity -= amount;
    }

    Collection<Order> orders() {
        return orders.values();
    }
}

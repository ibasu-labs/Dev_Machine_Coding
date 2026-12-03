package com.interview.app.repository;

import com.interview.app.model.Order;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class OrderRepository {

    private final ConcurrentHashMap<String, Order> orders = new ConcurrentHashMap<>();

    public Order save(Order order) {
        Objects.requireNonNull(order, "Order must not be null");
        Order existing = orders.putIfAbsent(order.getOrderId(), order);
        if (existing != null) {
            throw new IllegalStateException("Order ID already exists: " + order.getOrderId());
        }
        return order;
    }

    public Optional<Order> findById(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(orders.get(orderId));
    }

    public List<Order> findAll() {
        return List.copyOf(orders.values());
    }
}

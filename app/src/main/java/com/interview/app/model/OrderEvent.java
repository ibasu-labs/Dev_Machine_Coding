package com.interview.app.model;

import com.interview.app.enums.OrderStatus;

import java.time.Instant;
import java.util.UUID;

public class OrderEvent {

    private final String eventId;
    private final String orderId;
    private final OrderStatus eventType;
    private final String description;
    private final Instant timestamp;

    public OrderEvent(String orderId, OrderStatus eventType, String description) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be blank");
        }
        if (eventType == null) {
            throw new IllegalArgumentException("Event type must not be null");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Event description must not be blank");
        }
        this.eventId = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.eventType = eventType;
        this.description = description.trim();
        this.timestamp = Instant.now();
    }

    public String getEventId() {
        return eventId;
    }

    public String getOrderId() {
        return orderId;
    }

    public OrderStatus getEventType() {
        return eventType;
    }

    public String getDescription() {
        return description;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}

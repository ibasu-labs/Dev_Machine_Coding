package com.interview.app.model;

import com.interview.app.enums.OrderStauts;

import java.time.Instant;
import java.util.UUID;

public class OrderEvent {

    private final String eventId;
    private final String orderId;
    private final OrderStauts eventType;
    private final String description;
    private final Instant timestamp;

    public OrderEvent(String orderId, OrderStauts eventType, String description) {
        this(orderId, eventType, description, Instant.now());
    }

    public OrderEvent(
            String orderId, OrderStauts eventType, String description, Instant timestamp) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be blank");
        }
        if (eventType == null) {
            throw new IllegalArgumentException("Event type must not be null");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Event description must not be blank");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("Event timestamp must not be null");
        }
        this.eventId = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.eventType = eventType;
        this.description = description.trim();
        this.timestamp = timestamp;
    }

    public String getEventId() {
        return eventId;
    }

    public String getOrderId() {
        return orderId;
    }

    public OrderStauts getEventType() {
        return eventType;
    }

    public String getDescription() {
        return description;
    }

    public Instant getTimestamp() {
        return timestamp;
    }
}

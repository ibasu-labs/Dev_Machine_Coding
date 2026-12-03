package com.interview.app.model;

import com.interview.app.enums.OrderStauts;

import java.time.Instant;
import java.util.UUID;

public class Order {

    private final String orderId;
    private final String customerId;
    private final String itemId;
    private final String itemName;
    private final Instant createdAt;
    private final OrderEvent creationEvent;
    private String partnerId;
    private OrderStauts status;
    private Instant assignedAt;
    private Instant pickedUpAt;
    private Instant deliveredAt;

    public Order(String customerId, String itemId, String itemName) {
        this(customerId, itemId, itemName, Instant.now());
    }

    public Order(String customerId, String itemId, String itemName, Instant createdAt) {
        this.orderId = UUID.randomUUID().toString();
        this.customerId = requireText(customerId, "Customer ID");
        this.itemId = requireText(itemId, "Item ID");
        this.itemName = requireText(itemName, "Item name");
        if (createdAt == null) {
            throw new IllegalArgumentException("Creation timestamp must not be null");
        }
        this.createdAt = createdAt;
        this.status = OrderStauts.CREATED;
        this.creationEvent = new OrderEvent(
                orderId, OrderStauts.CREATED, "Order created", createdAt);
    }

    public synchronized OrderEvent queue() {
        transitionFrom(OrderStauts.CREATED);
        this.status = OrderStauts.QUEUED;
        return event("Order added to dispatch queue");
    }

    public synchronized OrderEvent assignTo(String partnerId) {
        if (status != OrderStauts.CREATED && status != OrderStauts.QUEUED) {
            throw new IllegalStateException(
                    "Order cannot be assigned from state " + status);
        }
        this.partnerId = requireText(partnerId, "Partner ID");
        this.assignedAt = Instant.now();
        this.status = OrderStauts.ASSIGNED;
        return event("Order assigned to delivery partner");
    }

    public synchronized OrderEvent pickUp() {
        transitionFrom(OrderStauts.ASSIGNED);
        this.pickedUpAt = Instant.now();
        this.status = OrderStauts.PICKED_UP;
        return event("Order picked up by delivery partner");
    }

    public synchronized OrderEvent deliver() {
        transitionFrom(OrderStauts.PICKED_UP);
        this.deliveredAt = Instant.now();
        this.status = OrderStauts.DELIVERED;
        return event("Order delivered");
    }

    public synchronized OrderEvent cancel() {
        if (status != OrderStauts.CREATED
                && status != OrderStauts.QUEUED
                && status != OrderStauts.ASSIGNED) {
            throw new IllegalStateException("Order cannot be cancelled from state " + status);
        }
        this.status = OrderStauts.CANCELLED;
        return event("Order cancelled");
    }

    private void transitionFrom(OrderStauts expectedStatus) {
        if (status != expectedStatus) {
            throw new IllegalStateException(
                    "Expected order state " + expectedStatus + " but was " + status);
        }
    }

    private OrderEvent event(String description) {
        return new OrderEvent(orderId, status, description);
    }

    public OrderEvent getCreationEvent() {
        return creationEvent;
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    public String getOrderId() {
        return orderId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getItemId() {
        return itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public synchronized String getPartnerId() {
        return partnerId;
    }

    public synchronized OrderStauts getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public synchronized Instant getAssignedAt() {
        return assignedAt;
    }

    public synchronized Instant getPickedUpAt() {
        return pickedUpAt;
    }

    public synchronized Instant getDeliveredAt() {
        return deliveredAt;
    }
}

package com.interview.app.model;

import com.interview.app.enums.ParnterStatus;

import java.util.UUID;

public class DeliveryPartner {

    private final String partnerId;
    private final String name;
    private ParnterStatus status;
    private String activeOrderId;
    private int completedDeliveries;
    private double totalRating;
    private int ratingCount;

    public DeliveryPartner(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Partner name must not be blank");
        }
        this.partnerId = UUID.randomUUID().toString();
        this.name = name.trim();
        this.status = ParnterStatus.AVAILABLE;
    }

    public synchronized void assignOrder(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Order ID must not be blank");
        }
        if (status != ParnterStatus.AVAILABLE) {
            throw new IllegalStateException("Partner is not available");
        }
        this.activeOrderId = orderId;
        this.status = ParnterStatus.BUSY;
    }

    public synchronized void releaseOrder(String orderId) {
        requireActiveOrder(orderId);
        this.activeOrderId = null;
        this.status = ParnterStatus.AVAILABLE;
    }

    public synchronized void completeOrder(String orderId) {
        requireActiveOrder(orderId);
        this.activeOrderId = null;
        this.status = ParnterStatus.AVAILABLE;
        this.completedDeliveries++;
    }

    public synchronized void addRating(double rating) {
        if (!Double.isFinite(rating) || rating < 1.0 || rating > 5.0) {
            throw new IllegalArgumentException("Rating must be between 1 and 5");
        }
        this.totalRating += rating;
        this.ratingCount++;
    }

    private void requireActiveOrder(String orderId) {
        if (activeOrderId == null || !activeOrderId.equals(orderId)) {
            throw new IllegalStateException("Order is not active for this partner");
        }
    }

    public String getPartnerId() {
        return partnerId;
    }

    public String getName() {
        return name;
    }

    public synchronized ParnterStatus getStatus() {
        return status;
    }

    public synchronized String getActiveOrderId() {
        return activeOrderId;
    }

    public synchronized int getCompletedDeliveries() {
        return completedDeliveries;
    }

    public synchronized double getTotalRating() {
        return totalRating;
    }

    public synchronized int getRatingCount() {
        return ratingCount;
    }

    public synchronized double getAverageRating() {
        return ratingCount == 0 ? 0.0 : totalRating / ratingCount;
    }
}

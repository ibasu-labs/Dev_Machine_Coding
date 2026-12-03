package com.interview.app.model;

import java.time.Instant;
import java.util.UUID;

public class Rating {

    private final String ratingId;
    private final String orderId;
    private final String customerId;
    private final String partnerId;
    private final double score;
    private final Instant createdAt;

    public Rating(
            String orderId,
            String customerId,
            String partnerId,
            double score,
            Instant createdAt) {
        this.ratingId = UUID.randomUUID().toString();
        this.orderId = requireText(orderId, "Order ID");
        this.customerId = requireText(customerId, "Customer ID");
        this.partnerId = requireText(partnerId, "Partner ID");
        if (!Double.isFinite(score) || score < 1.0 || score > 5.0) {
            throw new IllegalArgumentException("Rating must be between 1 and 5");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Rating timestamp must not be null");
        }
        this.score = score;
        this.createdAt = createdAt;
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    public String getRatingId() {
        return ratingId;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getPartnerId() {
        return partnerId;
    }

    public double getScore() {
        return score;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

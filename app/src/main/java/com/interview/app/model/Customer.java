package com.interview.app.model;

import java.util.UUID;

public class Customer {

    private final String customerId;
    private final String name;

    public Customer(String name) {
        this.customerId = UUID.randomUUID().toString();
        this.name = requireText(name, "Customer name");
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getName() {
        return name;
    }
}

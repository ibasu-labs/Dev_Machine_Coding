package com.interview.app.repository;

import com.interview.app.model.Customer;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class CustomerRepository {

    private final ConcurrentHashMap<String, Customer> customers = new ConcurrentHashMap<>();

    public Customer save(Customer customer) {
        Objects.requireNonNull(customer, "Customer must not be null");
        Customer existing = customers.putIfAbsent(customer.getCustomerId(), customer);
        if (existing != null) {
            throw new IllegalStateException("Customer ID already exists: " + customer.getCustomerId());
        }
        return customer;
    }

    public Optional<Customer> findById(String customerId) {
        if (customerId == null || customerId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(customers.get(customerId));
    }

    public List<Customer> findAll() {
        return List.copyOf(customers.values());
    }
}

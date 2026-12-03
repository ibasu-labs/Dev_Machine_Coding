package com.interview.app.service;

import com.interview.app.model.Customer;
import com.interview.app.repository.CustomerRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public Customer registerCustomer(String name) {
        return customerRepository.save(new Customer(name));
    }

    public Customer getCustomer(String customerId) {
        return customerRepository.findById(customerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Customer not found: " + customerId));
    }

    public List<Customer> getCustomers() {
        return customerRepository.findAll();
    }
}

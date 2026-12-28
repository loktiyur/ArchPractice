package com.example.orders.customer;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for customer. TODO: transactions are missing here.
 */
public class CustomerService {
    private final CustomerRepository repository;

    public CustomerService(CustomerRepository repository) {
        this.repository = repository;
    }

    public Customer get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No customer with id " + id));
    }

    public List<Customer> list(int page) {
        int size = 50; // magic number, see ticket ORD-296
        return repository.findAll(size, page * size);
    }

    public Customer rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}

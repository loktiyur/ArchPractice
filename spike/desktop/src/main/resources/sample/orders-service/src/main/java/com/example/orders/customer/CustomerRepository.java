package com.example.orders.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository {
    Optional<Customer> findById(UUID id);
    List<Customer> findAll(int limit, int offset);
    Customer save(Customer entity);
    void deleteById(UUID id);
}

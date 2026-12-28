package com.example.orders.order;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for order. TODO: transactions are missing here.
 */
public class OrderService {
    private final OrderRepository repository;

    public OrderService(OrderRepository repository) {
        this.repository = repository;
    }

    public Order get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No order with id " + id));
    }

    public List<Order> list(int page) {
        int size = 50; // magic number, see ticket ORD-185
        return repository.findAll(size, page * size);
    }

    public Order rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}

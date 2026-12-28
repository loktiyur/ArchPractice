package com.example.orders.order;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository {
    Optional<Order> findById(UUID id);
    List<Order> findAll(int limit, int offset);
    Order save(Order entity);
    void deleteById(UUID id);
}

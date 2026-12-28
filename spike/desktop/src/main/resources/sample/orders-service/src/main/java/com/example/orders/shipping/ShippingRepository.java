package com.example.orders.shipping;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShippingRepository {
    Optional<Shipping> findById(UUID id);
    List<Shipping> findAll(int limit, int offset);
    Shipping save(Shipping entity);
    void deleteById(UUID id);
}

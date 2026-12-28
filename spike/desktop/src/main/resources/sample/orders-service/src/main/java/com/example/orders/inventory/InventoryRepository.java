package com.example.orders.inventory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryRepository {
    Optional<Inventory> findById(UUID id);
    List<Inventory> findAll(int limit, int offset);
    Inventory save(Inventory entity);
    void deleteById(UUID id);
}

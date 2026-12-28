package com.example.orders.inventory;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for inventory. TODO: transactions are missing here.
 */
public class InventoryService {
    private final InventoryRepository repository;

    public InventoryService(InventoryRepository repository) {
        this.repository = repository;
    }

    public Inventory get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No inventory with id " + id));
    }

    public List<Inventory> list(int page) {
        int size = 50; // magic number, see ticket ORD-333
        return repository.findAll(size, page * size);
    }

    public Inventory rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}

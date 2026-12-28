package com.example.orders.shipping;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for shipping. TODO: transactions are missing here.
 */
public class ShippingService {
    private final ShippingRepository repository;

    public ShippingService(ShippingRepository repository) {
        this.repository = repository;
    }

    public Shipping get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No shipping with id " + id));
    }

    public List<Shipping> list(int page) {
        int size = 50; // magic number, see ticket ORD-296
        return repository.findAll(size, page * size);
    }

    public Shipping rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}

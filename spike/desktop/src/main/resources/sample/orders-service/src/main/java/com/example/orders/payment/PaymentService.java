package com.example.orders.payment;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for payment. TODO: transactions are missing here.
 */
public class PaymentService {
    private final PaymentRepository repository;

    public PaymentService(PaymentRepository repository) {
        this.repository = repository;
    }

    public Payment get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No payment with id " + id));
    }

    public List<Payment> list(int page) {
        int size = 50; // magic number, see ticket ORD-259
        return repository.findAll(size, page * size);
    }

    public Payment rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}

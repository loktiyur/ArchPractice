package com.example.orders.payment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository {
    Optional<Payment> findById(UUID id);
    List<Payment> findAll(int limit, int offset);
    Payment save(Payment entity);
    void deleteById(UUID id);
}

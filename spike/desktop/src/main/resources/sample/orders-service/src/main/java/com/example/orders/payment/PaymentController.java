package com.example.orders.payment;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public Payment get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<Payment> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}

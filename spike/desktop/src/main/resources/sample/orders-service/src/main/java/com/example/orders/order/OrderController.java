package com.example.orders.order;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public Order get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<Order> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}

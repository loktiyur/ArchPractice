package com.example.orders.shipping;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/shippings")
public class ShippingController {
    private final ShippingService service;

    public ShippingController(ShippingService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public Shipping get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<Shipping> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}

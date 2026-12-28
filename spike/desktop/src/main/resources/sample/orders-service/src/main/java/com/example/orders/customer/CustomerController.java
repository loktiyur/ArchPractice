package com.example.orders.customer;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public Customer get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<Customer> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}

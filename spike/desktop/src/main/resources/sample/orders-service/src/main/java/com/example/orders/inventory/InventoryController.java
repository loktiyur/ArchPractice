package com.example.orders.inventory;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/inventorys")
public class InventoryController {
    private final InventoryService service;

    public InventoryController(InventoryService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public Inventory get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<Inventory> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}

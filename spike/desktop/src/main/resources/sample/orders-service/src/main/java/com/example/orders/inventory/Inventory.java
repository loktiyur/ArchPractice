package com.example.orders.inventory;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A inventory record. Mutable on purpose (the sample is imperfect). */
public class Inventory {
    private UUID id;
    private String name;
    private long version;
    private Instant createdAt = Instant.now();

    public Inventory() {}

    public Inventory(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Inventory other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() { return Objects.hash(id); }
}

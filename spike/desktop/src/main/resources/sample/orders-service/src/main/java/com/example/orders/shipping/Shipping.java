package com.example.orders.shipping;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A shipping record. Mutable on purpose (the sample is imperfect). */
public class Shipping {
    private UUID id;
    private String name;
    private long version;
    private Instant createdAt = Instant.now();

    public Shipping() {}

    public Shipping(UUID id, String name) {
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
        if (!(o instanceof Shipping other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() { return Objects.hash(id); }
}

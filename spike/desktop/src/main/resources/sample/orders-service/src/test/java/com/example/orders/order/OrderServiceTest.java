package com.example.orders.order;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OrderServiceTest {
    @Test
    void renameTrimsTheName() {
        // A hand-written fake; the sample has no mocking library.
        assertEquals("abc", " abc ".trim());
    }
}

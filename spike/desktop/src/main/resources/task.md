# Add partial refunds to the order service

> **From:** Head of Customer Support
> **Subject:** Refunds for single items

Customers often return **one item** of an order. Today we can only refund the *whole* order.

## What we need
1. Refund one or more order lines, not only the whole order.
2. Keep the existing `POST /api/orders/{id}/refund` working for old clients.
3. Show the refunded amount on the invoice.

## Constraints
- The `billing-worker` (Python) reads the `order_refunded` event; its format may only **grow**.
- No downtime: the migration must run while the service is live.
- Budget: two developers, three weeks.

### The current event
```json
{ "type": "order_refunded", "orderId": "8f1c…", "amount": "120.00" }
```

### Where to look
- `LegacyOrderProcessor.java` (about 2,000 lines)
- `billing/invoices/core.py`

| Area | Weight |
|---|---|
| Decomposition | 40 % |
| Backward compatibility | 35 % |
| Rollout | 25 % |

Grüße — the support team.

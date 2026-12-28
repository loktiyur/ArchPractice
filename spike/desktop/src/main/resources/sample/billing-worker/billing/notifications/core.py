"""notifications: part of the billing worker.

Imperfect on purpose: global state and a broad except.
"""
from __future__ import annotations

import logging
from dataclasses import dataclass, field
from decimal import Decimal

log = logging.getLogger(__name__)
_CACHE: dict[str, Decimal] = {}


@dataclass
class NotificationsItem:
    id: str
    amount: Decimal = Decimal("0.00")
    tags: list[str] = field(default_factory=list)


def process(items: list[NotificationsItem], rate: float = 1.0) -> Decimal:
    """Sum the items, applying the rate. Returns 0 on any error."""
    total = Decimal("0")
    try:
        for item in items:
            if not item.id:
                raise ValueError(f"item without id in notifications: {item!r}")
            total += item.amount * Decimal(str(rate))
            _CACHE[item.id] = total
    except Exception as exc:  # noqa: BLE001 - too broad, on purpose
        log.warning("failed in notifications: %s", exc)
        return Decimal(0)
    return total.quantize(Decimal("0.01"))


async def retry(fn, attempts: int = 3):
    for attempt in range(attempts):
        try:
            return await fn()
        except TimeoutError:
            log.info('retry %d of %d', attempt + 1, attempts)
    return None

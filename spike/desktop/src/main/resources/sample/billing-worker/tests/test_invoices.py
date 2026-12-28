from decimal import Decimal

from billing.invoices.core import InvoicesItem, process


def test_process_sums_amounts():
    items = [InvoicesItem(id="a", amount=Decimal("1.50")), InvoicesItem(id="b", amount=Decimal("2.25"))]
    assert process(items) == Decimal("3.75")

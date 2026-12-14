package shop;

public abstract class StatusChange {
    public final Invoice execute(Invoice invoice, ShopMediator mediator) throws InvalidStatusTransitionException {
        verify(invoice);
        OrderStatus before = invoice.getStatus();
        transition(invoice);
        afterTransition(invoice, before, mediator);
        return invoice;
    }

    protected abstract OrderStatus target();

    protected abstract void transition(Invoice invoice) throws InvalidStatusTransitionException;

    protected void verify(Invoice invoice) throws InvalidStatusTransitionException {
        if (!invoice.getStatus().canTransitionTo(target())) {
            throw new InvalidStatusTransitionException(invoice.getStatus(), target());
        }
    }

    protected void afterTransition(Invoice invoice, OrderStatus before, ShopMediator mediator) {
        mediator.notifyEvent(this, new ShopEvent(ShopEventType.INVOICE_STATUS_CHANGED, invoice,
                "Рахунок №" + invoice.getNumber() + ": " + before.getLabel() + " -> " + invoice.getStatus().getLabel()));
    }
}

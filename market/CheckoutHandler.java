package shop;

public abstract class CheckoutHandler {
    private CheckoutHandler next;

    public CheckoutHandler linkWith(CheckoutHandler nextHandler) {
        this.next = nextHandler;
        return nextHandler;
    }

    public CheckoutHandler next() {
        return next;
    }

    public final void handle(CheckoutContext context) throws ShopException {
        context.setCurrentHandler(name());
        check(context);
        if (next != null) {
            next.handle(context);
        }
    }

    public abstract String name();

    protected abstract void check(CheckoutContext context) throws ShopException;
}

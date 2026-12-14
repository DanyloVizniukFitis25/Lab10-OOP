package shop;

import java.util.ArrayList;
import java.util.List;

public final class CheckoutChain {
    private CheckoutChain() {
    }

    public static CheckoutHandler standard() {
        CheckoutHandler first = new EmptyCartHandler();
        first.linkWith(new CustomerDataHandler())
                .linkWith(new StockAvailabilityHandler())
                .linkWith(new OrderLimitHandler())
                .linkWith(new WholesaleMinimumHandler())
                .linkWith(new InvoiceCreationHandler());
        return first;
    }

    public static List<String> names(CheckoutHandler first) {
        List<String> names = new ArrayList<>();
        for (CheckoutHandler h = first; h != null; h = h.next()) {
            names.add(h.name());
        }
        return names;
    }
}

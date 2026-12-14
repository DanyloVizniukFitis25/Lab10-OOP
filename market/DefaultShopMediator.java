package shop;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class DefaultShopMediator implements ShopMediator {
    private final Supplier<ShopData> data;
    private final Cart cart;
    private final RecentlyViewed recent;
    private final ActionLogger actions;
    private final Runnable save;
    private final Consumer<Invoice> invoiceWriter;
    private final Consumer<String> output;
    private final List<String> eventLog = new ArrayList<>();

    public DefaultShopMediator(Supplier<ShopData> data, Cart cart, RecentlyViewed recent, ActionLogger actions,
                               Runnable save, Consumer<Invoice> invoiceWriter, Consumer<String> output) {
        this.data = data;
        this.cart = cart;
        this.recent = recent;
        this.actions = actions;
        this.save = save;
        this.invoiceWriter = invoiceWriter;
        this.output = output;
    }

    @Override
    public void notifyEvent(Object sender, ShopEvent event) {
        eventLog.add(sender.getClass().getSimpleName() + " -> " + event.type() + ": " + event.message());
        switch (event.type()) {
            case PRODUCT_ADDED -> {
                actions.log(event.message());
                save.run();
            }
            case PRODUCT_REMOVED -> {
                Product product = (Product) event.subject();
                cart.remove(product.getId());
                recent.forget(product);
                actions.log(event.message());
                save.run();
            }
            case INVOICE_CREATED, INVOICE_STATUS_CHANGED -> {
                actions.log(event.message());
                save.run();
                invoiceWriter.accept((Invoice) event.subject());
            }
            case INVOICE_CANCELLED -> restock((Invoice) event.subject());
            case PAYMENT_RECEIVED -> {
                output.accept(event.message());
                actions.log(event.message());
            }
        }
    }

    public List<String> eventLog() {
        return new ArrayList<>(eventLog);
    }

    private void restock(Invoice invoice) {
        for (InvoiceLine line : invoice.getLines()) {
            data.get().getCatalog().find(line.getProductId()).ifPresentOrElse(
                    product -> product.setStock(product.getStock() + line.getQuantity()),
                    () -> AppLogger.error("Товар ID " + line.getProductId()
                            + " видалено з каталогу, залишок не відновлено", null));
        }
        output.accept("Товари з рахунку повернено на склад");
        actions.log("Скасовано рахунок №" + invoice.getNumber() + ", товари повернено на склад");
    }
}

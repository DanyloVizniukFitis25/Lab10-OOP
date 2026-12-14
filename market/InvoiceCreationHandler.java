package shop;

public class InvoiceCreationHandler extends CheckoutHandler {
    @Override
    public String name() {
        return "Формування рахунку";
    }

    @Override
    protected void check(CheckoutContext context) throws InsufficientStockException {
        if (context.isDryRun()) {
            return;
        }
        try {
            for (CartItem item : context.getCart().getItems()) {
                item.getProduct().reduceStock(item.getQuantity());
                context.getReserved().add(item);
            }
            ShopData data = context.getData();
            Invoice invoice = Invoice.builder()
                    .number(data.nextInvoiceNumber())
                    .customerName(context.getCustomerName())
                    .email(context.getEmail())
                    .phone(context.getPhone())
                    .fromCart(context.getCart())
                    .build();
            data.getInvoices().save(invoice);
            context.setInvoice(invoice);
        } catch (InsufficientStockException | RuntimeException e) {
            for (CartItem item : context.getReserved()) {
                Product p = item.getProduct();
                p.setStock(p.getStock() + item.getQuantity());
            }
            context.getReserved().clear();
            throw e;
        }
    }
}

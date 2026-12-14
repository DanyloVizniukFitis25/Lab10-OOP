package shop;

public interface AvailabilityState {
    ProductStatus status();

    boolean canOrder();

    int maxQuantity(int stock);

    String advice();
}

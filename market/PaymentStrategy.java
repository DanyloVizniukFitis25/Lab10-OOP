package shop;

public interface PaymentStrategy {
    String name();

    double fee(double amount);

    String instructions();

    default double totalToPay(double amount) {
        return amount + fee(amount);
    }
}

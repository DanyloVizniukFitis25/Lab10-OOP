package shop;

public interface OrderState {
    OrderStatus status();

    String description();

    OrderStatus pay() throws InvalidStatusTransitionException;

    OrderStatus ship() throws InvalidStatusTransitionException;

    OrderStatus deliver() throws InvalidStatusTransitionException;

    OrderStatus cancel() throws InvalidStatusTransitionException;

    default OrderStatus transition(OrderStatus target) throws InvalidStatusTransitionException {
        return switch (target) {
            case PAID -> pay();
            case SHIPPED -> ship();
            case DELIVERED -> deliver();
            case CANCELLED -> cancel();
            case NEW -> throw new InvalidStatusTransitionException(status(), OrderStatus.NEW);
        };
    }

    default boolean allows(OrderStatus target) {
        try {
            transition(target);
            return true;
        } catch (InvalidStatusTransitionException e) {
            return false;
        }
    }
}

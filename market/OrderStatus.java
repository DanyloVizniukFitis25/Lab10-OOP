package shop;

import java.util.ArrayList;
import java.util.List;

public enum OrderStatus {
    NEW("Новий", false, new NewState()),
    PAID("Оплачено", true, new PaidState()),
    SHIPPED("Відправлено", true, new ShippedState()),
    DELIVERED("Доставлено", true, new DeliveredState()),
    CANCELLED("Скасовано", false, new CancelledState());

    private final String label;
    private final boolean countsAsRevenue;
    private final OrderState state;

    OrderStatus(String label, boolean countsAsRevenue, OrderState state) {
        this.label = label;
        this.countsAsRevenue = countsAsRevenue;
        this.state = state;
    }

    public OrderState state() {
        return state;
    }

    public String getLabel() {
        return label;
    }

    public boolean countsAsRevenue() {
        return countsAsRevenue;
    }

    public boolean canTransitionTo(OrderStatus next) {
        return state.allows(next);
    }

    public List<OrderStatus> nextStatuses() {
        List<OrderStatus> result = new ArrayList<>();
        for (OrderStatus status : values()) {
            if (canTransitionTo(status)) {
                result.add(status);
            }
        }
        return result;
    }
}

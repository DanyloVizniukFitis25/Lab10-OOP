package shop;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public abstract class Product implements Serializable, Identifiable<Integer>, Comparable<Product>, Prototype<Product> {
    private static final long serialVersionUID = 8L;

    private final int id;
    private String name;
    private double price;
    private int stock;
    private transient List<ProductObserver> observers;
    private transient AvailabilityState availability;

    protected Product(int id, String name, double price, int stock) {
        this.id = id;
        setName(name);
        setPrice(price);
        setStock(stock);
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidInputException("назва", name, "Назва не може бути порожньою");
        }
        String oldName = this.name;
        this.name = name.trim();
        if (oldName != null && !oldName.equals(this.name)) {
            fire("name", oldName, this.name);
        }
    }

    public double getPrice() {
        return price;
    }

    public void setPrice(double price) {
        if (price < 0) {
            throw new InvalidInputException("ціна", price, "Ціна не може бути від'ємною");
        }
        double oldPrice = this.price;
        this.price = price;
        if (oldPrice != price) {
            fire("price", oldPrice, price);
        }
    }

    public int getStock() {
        return stock;
    }

    public void setStock(int stock) {
        if (stock < 0) {
            throw new InvalidInputException("кількість", stock, "Кількість не може бути від'ємною");
        }
        int oldStock = this.stock;
        this.stock = stock;
        this.availability = AvailabilityStates.forStock(stock);
        if (oldStock != stock) {
            fire("stock", oldStock, stock);
        }
    }

    public void reduceStock(int amount) throws InsufficientStockException {
        if (amount <= 0) {
            throw new InvalidInputException("кількість", amount, "Кількість має бути більшою за нуль");
        }
        if (amount > stock) {
            throw new InsufficientStockException(id, name, amount, stock);
        }
        int oldStock = stock;
        stock -= amount;
        availability = AvailabilityStates.forStock(stock);
        fire("stock", oldStock, stock);
    }

    public AvailabilityState getAvailability() {
        if (availability == null) {
            availability = AvailabilityStates.forStock(stock);
        }
        return availability;
    }

    public ProductStatus getStatus() {
        return getAvailability().status();
    }

    public void addObserver(ProductObserver observer) {
        if (observers == null) {
            observers = new ArrayList<>();
        }
        if (!observers.contains(observer)) {
            observers.add(observer);
        }
    }

    public void removeObserver(ProductObserver observer) {
        if (observers != null) {
            observers.remove(observer);
        }
    }

    private void fire(String field, Object oldValue, Object newValue) {
        if (observers == null || observers.isEmpty()) {
            return;
        }
        ProductChange change = new ProductChange(this, field, oldValue, newValue);
        for (ProductObserver observer : new ArrayList<>(observers)) {
            observer.onChange(change);
        }
    }

    public double getFinalPrice() {
        return price * (1 - getDiscountRate());
    }

    public abstract String getCategory();

    public abstract String getSpecificLabel();

    public abstract String getSpecificValue();

    public abstract void setSpecificValue(String value);

    public abstract double getDiscountRate();

    public abstract double getShippingFee(int quantity);

    public abstract String getSkuPrefix();

    public abstract <R> R accept(ProductVisitor<R> visitor);

    public abstract Product copyWithId(int newId);

    @Override
    public Product copy() {
        return copyWithId(id);
    }

    public String getSku() {
        return String.format("%s-%04d", getSkuPrefix(), id);
    }

    @Override
    public int compareTo(Product other) {
        return getSku().compareTo(other.getSku());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return id == ((Product) o).id;
    }

    @Override
    public int hashCode() {
        return Objects.hash(getCategory(), id);
    }

    @Override
    public String toString() {
        return String.format("%-4d %-8s %-12s %-24s %10.2f %6d %-12s %s: %s",
                id, getSku(), getCategory(), name, price, stock, getStatus().getLabel(), getSpecificLabel(), getSpecificValue());
    }
}

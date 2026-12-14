package shop;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;

public class Catalog implements Serializable, Iterable<Product> {
    private static final long serialVersionUID = 8L;

    private final Repository<Product, Integer> products = new Repository<>("Товар");
    private int nextId = 1;
    private transient volatile int modCount;
    private transient ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private transient List<ProductObserver> observers = new ArrayList<>();

    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        in.defaultReadObject();
        lock = new ReentrantReadWriteLock();
        observers = new ArrayList<>();
    }

    public int nextId() {
        lock.writeLock().lock();
        try {
            return nextId++;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public int peekNextId() {
        lock.readLock().lock();
        try {
            return nextId;
        } finally {
            lock.readLock().unlock();
        }
    }

    public void setNextId(int value) {
        lock.writeLock().lock();
        try {
            nextId = Math.max(nextId, value);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public Repository<Product, Integer> getRepository() {
        return products;
    }

    public void addObserver(ProductObserver observer) {
        lock.writeLock().lock();
        try {
            observers.add(observer);
            for (Product product : products.findAll()) {
                product.addObserver(observer);
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void add(Product product) {
        lock.writeLock().lock();
        try {
            products.save(product);
            attach(product);
            modCount++;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public void register(Product product) {
        lock.writeLock().lock();
        try {
            products.save(product);
            nextId = Math.max(nextId, product.getId() + 1);
            attach(product);
            modCount++;
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void attach(Product product) {
        for (ProductObserver observer : observers) {
            product.addObserver(observer);
        }
    }

    public Optional<Product> find(int id) {
        lock.readLock().lock();
        try {
            return products.findById(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    public Product get(int id) throws EntityNotFoundException {
        lock.readLock().lock();
        try {
            return products.getById(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    public Optional<Product> findBySku(String sku) {
        return findFirst(p -> p.getSku().equals(sku));
    }

    public Optional<Product> findFirst(Predicate<? super Product> filter) {
        lock.readLock().lock();
        try {
            return products.findFirst(filter);
        } finally {
            lock.readLock().unlock();
        }
    }

    public Optional<Product> remove(int id) {
        lock.writeLock().lock();
        try {
            Optional<Product> removed = products.deleteById(id);
            removed.ifPresent(product -> {
                for (ProductObserver observer : observers) {
                    product.removeObserver(observer);
                }
                modCount++;
            });
            return removed;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public int size() {
        lock.readLock().lock();
        try {
            return products.count();
        } finally {
            lock.readLock().unlock();
        }
    }

    public List<Product> getAll() {
        lock.readLock().lock();
        try {
            return products.findAll();
        } finally {
            lock.readLock().unlock();
        }
    }

    public int totalPages(int pageSize) {
        return pageCount(size(), pageSize);
    }

    public List<Product> getPage(int page, int pageSize) {
        return page(getAll(), page, pageSize);
    }

    public List<Product> search(SearchCriteria criteria) {
        lock.readLock().lock();
        try {
            return products.findAll(criteria::matches);
        } finally {
            lock.readLock().unlock();
        }
    }

    public Catalog copy() {
        Catalog copy = new Catalog();
        for (Product product : getAll()) {
            copy.register(product);
        }
        copy.setNextId(peekNextId());
        return copy;
    }

    @Override
    public Iterator<Product> iterator() {
        return new ProductIterator();
    }

    public Iterator<Product> safeIterator() {
        return new SnapshotIterator<>(getAll());
    }

    public Iterable<Product> safeIterable() {
        return this::safeIterator;
    }

    private final class ProductIterator implements Iterator<Product> {
        private final List<Product> snapshot = getAll();
        private int cursor = 0;
        private int lastReturned = -1;
        private int expectedModCount = modCount;

        @Override
        public boolean hasNext() {
            return cursor < snapshot.size();
        }

        @Override
        public Product next() {
            checkForComodification();
            if (!hasNext()) {
                throw new NoSuchElementException("Каталог більше не містить товарів");
            }
            lastReturned = cursor++;
            return snapshot.get(lastReturned);
        }

        @Override
        public void remove() {
            if (lastReturned < 0) {
                throw new IllegalStateException("Метод next() ще не викликався або товар уже видалено");
            }
            checkForComodification();
            Catalog.this.remove(snapshot.get(lastReturned).getId());
            expectedModCount = modCount;
            lastReturned = -1;
        }

        private void checkForComodification() {
            if (expectedModCount != modCount) {
                throw new ConcurrentModificationException("Каталог змінено під час обходу");
            }
        }
    }

    public static int pageCount(int total, int pageSize) {
        return Math.max(1, (int) Math.ceil(total / (double) pageSize));
    }

    public static List<Product> page(List<Product> list, int page, int pageSize) {
        int from = Math.max(0, (page - 1) * pageSize);
        if (from >= list.size()) {
            return new ArrayList<>();
        }
        int to = Math.min(list.size(), from + pageSize);
        return new ArrayList<>(list.subList(from, to));
    }
}

package shop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

public final class SnapshotIterator<T> implements Iterator<T> {
    private final List<T> snapshot;
    private int cursor;

    public SnapshotIterator(Collection<? extends T> source) {
        this.snapshot = new ArrayList<>(source);
    }

    @Override
    public boolean hasNext() {
        return cursor < snapshot.size();
    }

    @Override
    public T next() {
        if (cursor >= snapshot.size()) {
            throw new NoSuchElementException("Знімок колекції більше не містить елементів");
        }
        return snapshot.get(cursor++);
    }

    @Override
    public void remove() {
        throw new UnsupportedOperationException("Ітератор-знімок не змінює вихідну колекцію");
    }
}

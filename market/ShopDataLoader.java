package shop;

import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public abstract class ShopDataLoader {
    public final ShopData load() throws StorageException {
        checkSources();
        ShopData data = read();
        verify(data);
        return data;
    }

    public abstract String name();

    protected abstract List<Path> sources();

    protected abstract ShopData read() throws StorageException;

    protected void checkSources() throws StorageException {
        for (Path source : sources()) {
            if (!Files.isRegularFile(source)) {
                throw new StorageException(source, "Файл даних не знайдено", new FileNotFoundException(source.toString()));
            }
        }
    }

    protected void verify(ShopData data) throws StorageException {
        for (Invoice invoice : data.getInvoices().findAll()) {
            if (invoice.getNumber() >= data.getInvoiceCounter()) {
                throw new StorageException(sources().get(0), "Лічильник рахунків не узгоджений із даними",
                        new IllegalStateException("рахунок №" + invoice.getNumber() + ", наступний номер "
                                + data.getInvoiceCounter()));
            }
        }
    }
}

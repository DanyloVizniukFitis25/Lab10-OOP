package shop;

import java.util.List;

public interface ExportStrategy {
    String name();

    String extension();

    String render(List<Product> products);
}

package shop;

public interface ProductVisitor<R> {
    R visit(Electronics electronics);

    R visit(Clothing clothing);

    R visit(Book book);
}

package shop;

public interface Command {
    void execute();

    void undo();

    String description();
}

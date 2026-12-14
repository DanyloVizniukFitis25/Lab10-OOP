package shop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

public class CommandHistory {
    private final Deque<Command> undoStack = new ArrayDeque<>();
    private final Deque<Command> redoStack = new ArrayDeque<>();
    private final int limit;
    private final Runnable onChange;

    public CommandHistory(int limit, Runnable onChange) {
        this.limit = limit;
        this.onChange = onChange;
    }

    public void execute(Command command) {
        command.execute();
        undoStack.push(command);
        if (undoStack.size() > limit) {
            undoStack.removeLast();
        }
        redoStack.clear();
        onChange.run();
    }

    public Optional<Command> undo() {
        Command command = undoStack.poll();
        if (command == null) {
            return Optional.empty();
        }
        command.undo();
        redoStack.push(command);
        onChange.run();
        return Optional.of(command);
    }

    public Optional<Command> redo() {
        Command command = redoStack.poll();
        if (command == null) {
            return Optional.empty();
        }
        command.execute();
        undoStack.push(command);
        onChange.run();
        return Optional.of(command);
    }

    public List<String> undoDescriptions() {
        List<String> result = new ArrayList<>();
        for (Command c : undoStack) {
            result.add(c.description());
        }
        return result;
    }

    public int redoSize() {
        return redoStack.size();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}

package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.application.Platform;
import javafx.scene.Node;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Manages a stack of focus frames so modal dialogs (e.g., Alt+C master creation)
 * or the Ctrl+N calculator panel can return focus to the exact previous input control.
 */
public final class FocusStack {

    public record FocusFrame(Node targetNode, Runnable onRestore) {
        public FocusFrame {
            Objects.requireNonNull(targetNode, "targetNode must not be null");
        }
    }

    private final Deque<FocusFrame> stack = new ArrayDeque<>();

    public void push(Node node) {
        push(node, null);
    }

    public void push(Node node, Runnable onRestore) {
        if (node == null) {
            return;
        }
        stack.push(new FocusFrame(node, onRestore));
    }

    /**
     * Pops the most recent focus frame and requests focus back on the FX Application Thread.
     */
    public boolean popAndRestore() {
        if (stack.isEmpty()) {
            return false;
        }
        FocusFrame frame = stack.pop();
        Runnable restoreTask = () -> {
            if (frame.onRestore() != null) {
                frame.onRestore().run();
            }
            if (frame.targetNode().getScene() != null) {
                frame.targetNode().requestFocus();
            }
        };
        if (Platform.isFxApplicationThread()) {
            restoreTask.run();
        } else {
            Platform.runLater(restoreTask);
        }
        return true;
    }

    public int size() {
        return stack.size();
    }

    public void clear() {
        stack.clear();
    }
}

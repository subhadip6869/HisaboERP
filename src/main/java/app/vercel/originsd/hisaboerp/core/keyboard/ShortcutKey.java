package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.util.Objects;

/**
 * Immutable key combination descriptor for Tally ERP 9 shortcuts.
 */
public record ShortcutKey(KeyCode code, boolean alt, boolean ctrl, boolean shift) {

    public ShortcutKey {
        Objects.requireNonNull(code, "code must not be null");
    }

    public static ShortcutKey of(KeyCode code) {
        return new ShortcutKey(code, false, false, false);
    }

    public static ShortcutKey alt(KeyCode code) {
        return new ShortcutKey(code, true, false, false);
    }

    public static ShortcutKey ctrl(KeyCode code) {
        return new ShortcutKey(code, false, true, false);
    }

    public static ShortcutKey fromEvent(KeyEvent event) {
        return new ShortcutKey(
                event.getCode(),
                event.isAltDown(),
                event.isControlDown(),
                event.isShiftDown()
        );
    }

    public String displayLabel() {
        StringBuilder sb = new StringBuilder();
        if (ctrl) sb.append("Ctrl+");
        if (alt) sb.append("Alt+");
        if (shift) sb.append("Shift+");
        sb.append(code.getName());
        return sb.toString();
    }
}

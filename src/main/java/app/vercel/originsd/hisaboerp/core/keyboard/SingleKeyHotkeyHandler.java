package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.scene.input.KeyCode;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles single-letter Tally menu hotkeys (e.g. A = Accounts Info, V = Vouchers, B = Balance Sheet)
 * when the user is not typing inside a text input control.
 */
public final class SingleKeyHotkeyHandler {

    private final Map<KeyCode, Runnable> hotkeys = new ConcurrentHashMap<>();

    public void register(char letter, Runnable action) {
        Objects.requireNonNull(action, "action must not be null");
        KeyCode code = KeyCode.getKeyCode(String.valueOf(Character.toUpperCase(letter)));
        if (code == null) {
            throw new IllegalArgumentException("Unsupported hotkey letter: " + letter);
        }
        hotkeys.put(code, action);
    }

    public void clear() {
        hotkeys.clear();
    }

    public boolean handle(KeyCode code) {
        if (code == null) {
            return false;
        }
        Runnable action = hotkeys.get(code);
        if (action != null) {
            action.run();
            return true;
        }
        return false;
    }
}

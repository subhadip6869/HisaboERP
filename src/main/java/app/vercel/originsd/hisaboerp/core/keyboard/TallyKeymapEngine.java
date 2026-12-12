package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.awt.AWTException;
import java.util.Objects;

/**
 * Installs Tally ERP 9 keyboard behavior onto a JavaFX Scene:
 * 1. Global & screen-scoped function/modifier shortcuts via EventFilter
 * 2. Enter-to-advance focus on form controls (outside buttons/tables/textareas)
 * 3. Single-letter menu hotkeys when not typing in an input control
 */
public final class TallyKeymapEngine {

    private final ShortcutRegistry shortcutRegistry;
    private final SingleKeyHotkeyHandler singleKeyHandler;
    private final FocusStack focusStack;

    public TallyKeymapEngine(
            ShortcutRegistry shortcutRegistry,
            SingleKeyHotkeyHandler singleKeyHandler,
            FocusStack focusStack
    ) {
        this.shortcutRegistry = Objects.requireNonNull(shortcutRegistry, "shortcutRegistry");
        this.singleKeyHandler = Objects.requireNonNull(singleKeyHandler, "singleKeyHandler");
        this.focusStack = Objects.requireNonNull(focusStack, "focusStack");
    }

    public void install(Scene scene) {
        Objects.requireNonNull(scene, "scene must not be null");
        EventHandler<KeyEvent> filter = event -> handleKeyPressed(scene, event);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, filter);
    }

    private void handleKeyPressed(Scene scene, KeyEvent event) {
        ShortcutKey shortcutKey = ShortcutKey.fromEvent(event);
        if (shortcutRegistry.dispatch(shortcutKey)) {
            event.consume();
            return;
        }

        Node focusOwner = scene.getFocusOwner();
        boolean isTypingInText = isTypingInput(focusOwner);

        if (event.getCode() == KeyCode.ENTER && !event.isAltDown() && !event.isControlDown() && !event.isShiftDown()) {
            if (shouldAdvanceFocusOnEnter(focusOwner)) {
                advanceFocus(focusOwner);
                event.consume();
                return;
            }
        }

        if (!isTypingInText
                && !event.isAltDown()
                && !event.isControlDown()
                && !event.isShiftDown()
                && !event.isMetaDown()) {
            if (singleKeyHandler.handle(event.getCode())) {
                event.consume();
            }
        }
    }

    static boolean isTypingInput(Node focusOwner) {
        Node current = focusOwner;
        while (current != null) {
            if (current instanceof TextInputControl) {
                return true;
            }
            if (current instanceof ComboBox<?> cb && cb.isEditable()) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    private boolean shouldAdvanceFocusOnEnter(Node focusOwner) {
        if (focusOwner == null || hasCustomEnterNavigation(focusOwner)) {
            return false;
        }
        if (focusOwner instanceof ButtonBase || focusOwner instanceof TableView<?> || focusOwner instanceof TextArea) {
            return false;
        }
        return focusOwner instanceof TextInputControl || focusOwner instanceof ComboBoxBase<?>;
    }

    private static boolean hasCustomEnterNavigation(Node node) {
        Node current = node;
        while (current != null) {
            if (Boolean.TRUE.equals(current.getProperties().get("hisaboerp.customEnterNavigation"))) {
                return true;
            }
            current = current.getParent();
        }
        return false;
    }

    private void advanceFocus(Node current) {
        try {
            // Trigger standard JavaFX focus traversal forward
            java.awt.Robot robot = new java.awt.Robot();
            robot.keyPress(java.awt.event.KeyEvent.VK_TAB);
            robot.keyRelease(java.awt.event.KeyEvent.VK_TAB);
        } catch (AWTException | SecurityException ignored) {
            // Fallback if headless/restricted
        }
    }

    public ShortcutRegistry getShortcutRegistry() {
        return shortcutRegistry;
    }

    public SingleKeyHotkeyHandler getSingleKeyHandler() {
        return singleKeyHandler;
    }

    public FocusStack getFocusStack() {
        return focusStack;
    }
}

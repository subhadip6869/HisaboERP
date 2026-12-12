package app.vercel.originsd.hisaboerp.shared.ui;

import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Labeled;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import javafx.util.StringConverter;

/**
 * Centralized, theme-aware Tooltip utility with consistent enterprise timing,
 * shortcut formatting, and dynamic value mirroring across controls.
 */
public final class TooltipHelper {

    private static final String TOOLTIP_KEY = "hisaboerp.managedTooltip";

    private TooltipHelper() {
    }

    /**
     * Applies standard enterprise timing and wrapping defaults to a Tooltip.
     */
    public static Tooltip configure(Tooltip tooltip) {
        tooltip.setShowDelay(Duration.millis(250));
        tooltip.setShowDuration(Duration.seconds(10));
        tooltip.setHideDelay(Duration.millis(100));
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(340);
        return tooltip;
    }

    /**
     * Installs or updates a tooltip on any JavaFX Node or Control.
     */
    public static void install(Node node, String text) {
        if (node == null) {
            return;
        }
        if (text == null || text.isBlank()) {
            uninstall(node);
            return;
        }
        Tooltip tooltip = getOrCreateTooltip(node);
        tooltip.setText(text.trim());
    }

    /**
     * Installs a formatted tooltip: "Title (Shortcut)\nDescription".
     */
    public static void installWithShortcut(Node node, String title, String shortcut, String description) {
        if (node == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (title != null && !title.isBlank()) {
            sb.append(title.trim());
        }
        if (shortcut != null && !shortcut.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(" ");
            }
            sb.append("(").append(shortcut.trim()).append(")");
        }
        if (description != null && !description.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append("\n");
            }
            sb.append(description.trim());
        }
        install(node, sb.toString());
    }

    /**
     * Mirrors a ComboBox's selected value (via its StringConverter) onto its tooltip,
     * falling back to {@code fallbackPrompt} when empty.
     */
    public static <T> void bindDynamicValue(ComboBox<T> comboBox, String fallbackPrompt) {
        if (comboBox == null) {
            return;
        }
        Runnable sync = () -> {
            T val = comboBox.getValue();
            String text = null;
            if (val != null) {
                StringConverter<T> conv = comboBox.getConverter();
                text = conv != null ? conv.toString(val) : String.valueOf(val);
            } else if (comboBox.isEditable() && comboBox.getEditor() != null
                    && comboBox.getEditor().getText() != null && !comboBox.getEditor().getText().isBlank()) {
                text = comboBox.getEditor().getText();
            }
            if (text == null || text.isBlank()) {
                text = fallbackPrompt;
            }
            install(comboBox, text);
        };
        comboBox.valueProperty().addListener((obs, o, n) -> sync.run());
        if (comboBox.isEditable() && comboBox.getEditor() != null) {
            comboBox.getEditor().textProperty().addListener((obs, o, n) -> sync.run());
        }
        sync.run();
    }

    /**
     * Mirrors a Labeled control's text (labels, badges, status chips) onto its tooltip.
     */
    public static void bindDynamicText(Labeled labeled) {
        if (labeled == null) {
            return;
        }
        Runnable sync = () -> install(labeled, labeled.getText());
        labeled.textProperty().addListener((obs, o, n) -> sync.run());
        sync.run();
    }

    /**
     * Shows field guidance when empty, or the full current value when populated.
     */
    public static void installOnTextField(TextInputControl input, String guidance) {
        if (input == null) {
            return;
        }
        Runnable sync = () -> {
            String val = input.getText();
            if (val == null || val.isBlank()) {
                install(input, guidance);
            } else if (guidance != null && !guidance.isBlank()) {
                install(input, guidance + "\nValue: " + val.trim());
            } else {
                install(input, val.trim());
            }
        };
        input.textProperty().addListener((obs, o, n) -> sync.run());
        sync.run();
    }

    private static Tooltip getOrCreateTooltip(Node node) {
        if (node instanceof Control control) {
            Tooltip existing = control.getTooltip();
            if (existing != null) {
                return configure(existing);
            }
            Tooltip created = configure(new Tooltip());
            control.setTooltip(created);
            return created;
        }
        Object stored = node.getProperties().get(TOOLTIP_KEY);
        if (stored instanceof Tooltip existing) {
            return configure(existing);
        }
        Tooltip created = configure(new Tooltip());
        node.getProperties().put(TOOLTIP_KEY, created);
        Tooltip.install(node, created);
        return created;
    }

    private static void uninstall(Node node) {
        if (node instanceof Control control) {
            control.setTooltip(null);
            return;
        }
        Object stored = node.getProperties().remove(TOOLTIP_KEY);
        if (stored instanceof Tooltip existing) {
            Tooltip.uninstall(node, existing);
        }
    }
}

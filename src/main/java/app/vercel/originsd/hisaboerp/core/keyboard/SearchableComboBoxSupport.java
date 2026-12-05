package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.skin.ComboBoxListViewSkin;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Enhances any JavaFX {@link ComboBox} into a keyboard-first searchable suggestion dropdown:
 * <ul>
 *   <li>Automatically expands the dropdown list when the control or its editor receives focus.</li>
 *   <li>Supports live multi-token case-insensitive type-to-search filtering with full Backspace support.</li>
 *   <li>Handles Up/Down arrow navigation starting from index 0 (even for single-item results).</li>
 *   <li>Commits the highlighted or first matching item on Enter and restores valid selection on blur.</li>
 * </ul>
 */
public final class SearchableComboBoxSupport {

    private static final String KEY_MASTER_ITEMS = "hisaboerp.searchable.masterItems";
    private static final String KEY_UPDATING = "hisaboerp.searchable.updating";
    private static final String KEY_LAST_COMMITTED = "hisaboerp.searchable.lastCommitted";
    private static final String KEY_POPUP_FILTER_ATTACHED = "hisaboerp.searchable.popupFilterAttached";
    private static final String KEY_LABEL_EXTRACTOR = "hisaboerp.searchable.labelExtractor";

    private SearchableComboBoxSupport() {
    }

    public static <T> void install(ComboBox<T> comboBox, Function<T, String> labelExtractor) {
        Objects.requireNonNull(comboBox, "comboBox must not be null");
        Objects.requireNonNull(labelExtractor, "labelExtractor must not be null");

        List<T> initialMaster = new ArrayList<>(comboBox.getItems());
        comboBox.getProperties().put(KEY_MASTER_ITEMS, initialMaster);
        comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
        comboBox.getProperties().put(KEY_LABEL_EXTRACTOR, labelExtractor);
        if (comboBox.getValue() != null) {
            comboBox.getProperties().put(KEY_LAST_COMMITTED, comboBox.getValue());
        }

        comboBox.setEditable(true);
        comboBox.setVisibleRowCount(10);
        comboBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(T item) {
                return item == null ? "" : nullSafe(labelExtractor.apply(item));
            }

            @Override
            public T fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                T current = comboBox.getValue();
                if (current != null && nullSafe(labelExtractor.apply(current)).equalsIgnoreCase(text.trim())) {
                    return current;
                }
                List<T> master = getMasterItems(comboBox);
                for (T item : master) {
                    if (nullSafe(labelExtractor.apply(item)).equalsIgnoreCase(text.trim())) {
                        return item;
                    }
                }
                return null;
            }
        });

        TextField editor = comboBox.getEditor();

        Runnable syncEditorToCommitted = () -> {
            comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
            try {
                @SuppressWarnings("unchecked")
                T selected = comboBox.getValue() != null
                        ? comboBox.getValue()
                        : (T) comboBox.getProperties().get(KEY_LAST_COMMITTED);
                if (selected != null && comboBox.getValue() == null) {
                    comboBox.setValue(selected);
                }
                String text = selected == null ? "" : nullSafe(labelExtractor.apply(selected));
                if (!text.equals(editor.getText())) {
                    editor.setText(text);
                }
            } finally {
                comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
            }
        };

        comboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (Boolean.TRUE.equals(comboBox.getProperties().get(KEY_UPDATING))) {
                return;
            }
            if (newVal != null) {
                comboBox.getProperties().put(KEY_LAST_COMMITTED, newVal);
                comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
                try {
                    String text = nullSafe(labelExtractor.apply(newVal));
                    if (!text.equals(editor.getText())) {
                        editor.setText(text);
                        editor.positionCaret(text.length());
                    }
                } finally {
                    comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
                }
            }
        });

        editor.textProperty().addListener((obs, oldText, newText) -> {
            if (Boolean.TRUE.equals(comboBox.getProperties().get(KEY_UPDATING))) {
                return;
            }
            if (!editor.isFocused() && !comboBox.isFocused()) {
                return;
            }
            String query = newText == null ? "" : newText;
            int caret = editor.getCaretPosition();

            List<T> master = getMasterItems(comboBox);
            @SuppressWarnings("unchecked")
            T committed = comboBox.getValue() != null
                    ? comboBox.getValue()
                    : (T) comboBox.getProperties().get(KEY_LAST_COMMITTED);
            String committedLabel = committed == null ? "" : nullSafe(labelExtractor.apply(committed));
            List<T> filtered = query.equals(committedLabel)
                    ? master
                    : filterItems(master, labelExtractor, query);

            comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
            try {
                ObservableList<T> currentItems = comboBox.getItems();
                if (currentItems != null) {
                    currentItems.setAll(filtered);
                } else {
                    comboBox.setItems(FXCollections.observableArrayList(filtered));
                }
                clearPopupAndComboSelection(comboBox);
                if (!query.equals(committedLabel)) {
                    comboBox.setValue(null);
                }
                if (!query.equals(editor.getText())) {
                    editor.setText(query);
                    editor.positionCaret(Math.min(caret, query.length()));
                }
            } finally {
                comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
            }
            if (!filtered.isEmpty() && !comboBox.isShowing()) {
                comboBox.show();
            }
        });

        editor.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused) {
                List<T> master = getMasterItems(comboBox);
                String existing = editor.getText();
                comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
                try {
                    if (comboBox.getItems() != null) {
                        comboBox.getItems().setAll(master);
                    } else {
                        comboBox.setItems(FXCollections.observableArrayList(master));
                    }
                    if (existing != null && !existing.equals(editor.getText())) {
                        editor.setText(existing);
                    }
                } finally {
                    comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
                }
                Platform.runLater(() -> {
                    if (editor.isFocused()) {
                        editor.selectAll();
                        if (!comboBox.getItems().isEmpty() && !comboBox.isShowing()) {
                            comboBox.show();
                        }
                    }
                });
            } else {
                List<T> master = getMasterItems(comboBox);
                comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
                try {
                    if (comboBox.getItems() != null) {
                        comboBox.getItems().setAll(master);
                    }
                } finally {
                    comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
                }
                syncEditorToCommitted.run();
            }
        });

        comboBox.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused && !editor.isFocused()) {
                Platform.runLater(() -> {
                    if (comboBox.isFocused() && !editor.isFocused()) {
                        editor.requestFocus();
                    }
                });
            }
        });

        EventHandler<KeyEvent> navKeyFilter = event ->
                handleNavigationKey(event, comboBox, editor, labelExtractor, syncEditorToCommitted);

        comboBox.addEventFilter(KeyEvent.KEY_PRESSED, navKeyFilter);
        editor.addEventFilter(KeyEvent.KEY_PRESSED, navKeyFilter);

        comboBox.showingProperty().addListener((obs, wasShowing, isShowing) -> {
            if (isShowing) {
                attachPopupListViewFilter(comboBox, navKeyFilter);
            }
        });
    }

    private static <T> void handleNavigationKey(
            KeyEvent event,
            ComboBox<T> comboBox,
            TextField editor,
            Function<T, String> labelExtractor,
            Runnable syncEditorToCommitted
    ) {
        if (event.isConsumed()) {
            return;
        }
        if (event.getCode() == KeyCode.DOWN) {
            if (!comboBox.isShowing()) {
                comboBox.show();
            }
            int size = comboBox.getItems().size();
            if (size > 0) {
                int idx = getCurrentPopupOrComboIndex(comboBox);
                int next = idx < 0 ? 0 : Math.min(idx + 1, size - 1);
                selectIndexWithoutClearingFilter(comboBox, editor, next);
            }
            event.consume();
        } else if (event.getCode() == KeyCode.UP) {
            if (!comboBox.isShowing()) {
                comboBox.show();
            }
            int size = comboBox.getItems().size();
            if (size > 0) {
                int idx = getCurrentPopupOrComboIndex(comboBox);
                int prev = idx < 0 ? size - 1 : Math.max(idx - 1, 0);
                selectIndexWithoutClearingFilter(comboBox, editor, prev);
            }
            event.consume();
        } else if (event.getCode() == KeyCode.ESCAPE && comboBox.isShowing()) {
            comboBox.hide();
            syncEditorToCommitted.run();
            event.consume();
        } else if (event.getCode() == KeyCode.ENTER) {
            T chosen = getSelectedItem(comboBox);
            if (chosen == null && !comboBox.getItems().isEmpty()) {
                chosen = comboBox.getItems().get(0);
            }
            if (chosen != null) {
                comboBox.getProperties().put(KEY_LAST_COMMITTED, chosen);
                comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
                try {
                    comboBox.setValue(chosen);
                    comboBox.getSelectionModel().select(chosen);
                    String text = nullSafe(labelExtractor.apply(chosen));
                    editor.setText(text);
                    editor.positionCaret(text.length());
                } finally {
                    comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
                }
                comboBox.hide();
            }
        }
    }

    private static <T> void attachPopupListViewFilter(ComboBox<T> comboBox, EventHandler<KeyEvent> navKeyFilter) {
        ListView<T> listView = findPopupListView(comboBox);
        if (listView != null && !Boolean.TRUE.equals(listView.getProperties().get(KEY_POPUP_FILTER_ATTACHED))) {
            listView.getProperties().put(KEY_POPUP_FILTER_ATTACHED, Boolean.TRUE);
            listView.addEventFilter(KeyEvent.KEY_PRESSED, navKeyFilter);
        }
    }

    private static <T> int getCurrentPopupOrComboIndex(ComboBox<T> comboBox) {
        ListView<T> listView = findPopupListView(comboBox);
        if (listView != null) {
            int lvIdx = listView.getSelectionModel().getSelectedIndex();
            if (lvIdx >= 0) {
                return lvIdx;
            }
        }
        return comboBox.getSelectionModel().getSelectedIndex();
    }

    private static <T> T getSelectedItem(ComboBox<T> comboBox) {
        ListView<T> listView = findPopupListView(comboBox);
        if (listView != null) {
            T lvItem = listView.getSelectionModel().getSelectedItem();
            if (lvItem != null) {
                return lvItem;
            }
        }
        return comboBox.getSelectionModel().getSelectedItem();
    }

    private static <T> void clearPopupAndComboSelection(ComboBox<T> comboBox) {
        comboBox.getSelectionModel().clearSelection();
        ListView<T> listView = findPopupListView(comboBox);
        if (listView != null) {
            listView.getSelectionModel().clearSelection();
            listView.getFocusModel().focus(-1);
        }
    }

    private static <T> void selectIndexWithoutClearingFilter(
            ComboBox<T> comboBox,
            TextField editor,
            int index
    ) {
        if (index < 0 || index >= comboBox.getItems().size()) {
            return;
        }
        String typedQuery = editor.getText();
        int caret = editor.getCaretPosition();
        comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
        try {
            comboBox.getSelectionModel().select(index);
            ListView<T> listView = findPopupListView(comboBox);
            if (listView != null) {
                listView.getSelectionModel().select(index);
                listView.getFocusModel().focus(index);
                listView.scrollTo(index);
            }
            T item = comboBox.getItems().get(index);
            if (item != null) {
                comboBox.getProperties().put(KEY_LAST_COMMITTED, item);
            }
            if (typedQuery != null && !typedQuery.equals(editor.getText())) {
                editor.setText(typedQuery);
                editor.positionCaret(Math.min(caret, typedQuery.length()));
            }
        } finally {
            comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> ListView<T> findPopupListView(ComboBox<T> comboBox) {
        if (comboBox.getSkin() instanceof ComboBoxListViewSkin<?> skin) {
            Node popupContent = skin.getPopupContent();
            if (popupContent instanceof ListView<?> lv) {
                return (ListView<T>) lv;
            }
        }
        return null;
    }

    public static <T> Optional<T> requireValidSelection(ComboBox<T> comboBox) {
        if (comboBox == null) {
            return Optional.empty();
        }
        T current = comboBox.getValue();
        @SuppressWarnings("unchecked")
        Function<T, String> extractor = (Function<T, String>) comboBox.getProperties().get(KEY_LABEL_EXTRACTOR);
        if (!comboBox.isEditable() || extractor == null) {
            return Optional.ofNullable(current);
        }
        String editorText = comboBox.getEditor() != null ? comboBox.getEditor().getText() : "";
        String trimmed = editorText == null ? "" : editorText.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        if (current != null && nullSafe(extractor.apply(current)).equalsIgnoreCase(trimmed)) {
            return Optional.of(current);
        }
        for (T item : getMasterItems(comboBox)) {
            if (nullSafe(extractor.apply(item)).equalsIgnoreCase(trimmed)) {
                comboBox.getProperties().put(KEY_LAST_COMMITTED, item);
                comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
                try {
                    comboBox.setValue(item);
                } finally {
                    comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
                }
                return Optional.of(item);
            }
        }
        return Optional.empty();
    }

    public static <T> void setItems(ComboBox<T> comboBox, List<T> items) {
        Objects.requireNonNull(comboBox, "comboBox must not be null");
        List<T> copy = items == null ? List.of() : List.copyOf(items);
        comboBox.getProperties().put(KEY_MASTER_ITEMS, copy);
        comboBox.getProperties().put(KEY_UPDATING, Boolean.TRUE);
        try {
            T previous = comboBox.getValue();
            if (comboBox.getItems() != null) {
                comboBox.getItems().setAll(copy);
            } else {
                comboBox.setItems(FXCollections.observableArrayList(copy));
            }
            if (previous != null && copy.contains(previous)) {
                comboBox.setValue(previous);
                comboBox.getProperties().put(KEY_LAST_COMMITTED, previous);
            }
        } finally {
            comboBox.getProperties().put(KEY_UPDATING, Boolean.FALSE);
        }
    }

    public static <T> List<T> filterItems(List<T> master, Function<T, String> labelExtractor, String query) {
        if (master == null || master.isEmpty()) {
            return List.of();
        }
        if (query == null || query.isBlank()) {
            return master;
        }
        String[] tokens = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<T> matches = new ArrayList<>();
        for (T item : master) {
            String label = nullSafe(labelExtractor.apply(item)).toLowerCase(Locale.ROOT);
            boolean allMatch = true;
            for (String token : tokens) {
                if (!label.contains(token)) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                matches.add(item);
            }
        }
        return matches;
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> getMasterItems(ComboBox<T> comboBox) {
        Object raw = comboBox.getProperties().get(KEY_MASTER_ITEMS);
        if (raw instanceof List<?> list) {
            return (List<T>) list;
        }
        return List.copyOf(comboBox.getItems());
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}

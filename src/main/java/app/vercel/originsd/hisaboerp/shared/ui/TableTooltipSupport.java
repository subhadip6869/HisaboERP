package app.vercel.originsd.hisaboerp.shared.ui;

import javafx.collections.ListChangeListener;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.util.Callback;

/**
 * Attaches non-intrusive hover tooltips to every cell of a TableView or TreeTableView
 * so truncated values are always readable in full on hover.
 */
public final class TableTooltipSupport {

    private static final String WRAPPED_KEY = "hisaboerp.cellTooltipWrapped";

    private TableTooltipSupport() {
    }

    public static void enableCellTooltips(TableView<?> table) {
        if (table == null) {
            return;
        }
        table.getColumns().forEach(TableTooltipSupport::wrapTableColumn);
        table.getColumns().addListener((ListChangeListener<TableColumn<?, ?>>) change -> {
            while (change.next()) {
                if (change.wasAdded()) {
                    change.getAddedSubList().forEach(TableTooltipSupport::wrapTableColumn);
                }
            }
        });
    }

    public static void enableTreeCellTooltips(TreeTableView<?> treeTable) {
        if (treeTable == null) {
            return;
        }
        treeTable.getColumns().forEach(TableTooltipSupport::wrapTreeColumn);
        treeTable.getColumns().addListener((ListChangeListener<TreeTableColumn<?, ?>>) change -> {
            while (change.next()) {
                if (change.wasAdded()) {
                    change.getAddedSubList().forEach(TableTooltipSupport::wrapTreeColumn);
                }
            }
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <S, T> void wrapTableColumn(TableColumn<S, T> col) {
        if (col == null) {
            return;
        }
        if (!col.getColumns().isEmpty()) {
            for (TableColumn<S, ?> sub : col.getColumns()) {
                wrapTableColumn(sub);
            }
            return;
        }
        if (Boolean.TRUE.equals(col.getProperties().get(WRAPPED_KEY))) {
            return;
        }
        col.getProperties().put(WRAPPED_KEY, Boolean.TRUE);

        Callback prevFactory = col.getCellFactory();
        col.setCellFactory(column -> {
            TableCell cell = prevFactory != null
                    ? (TableCell) prevFactory.call(column)
                    : (TableCell) TableColumn.DEFAULT_CELL_FACTORY.call(column);
            if (cell != null) {
                cell.textProperty().addListener((obs, o, n) -> syncCellTooltip(cell, (String) n));
                cell.itemProperty().addListener((obs, o, n) -> syncCellTooltip(cell, cell.getText()));
            }
            return cell;
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <S, T> void wrapTreeColumn(TreeTableColumn<S, T> col) {
        if (col == null) {
            return;
        }
        if (!col.getColumns().isEmpty()) {
            for (TreeTableColumn<S, ?> sub : col.getColumns()) {
                wrapTreeColumn(sub);
            }
            return;
        }
        if (Boolean.TRUE.equals(col.getProperties().get(WRAPPED_KEY))) {
            return;
        }
        col.getProperties().put(WRAPPED_KEY, Boolean.TRUE);

        Callback prevFactory = col.getCellFactory();
        col.setCellFactory(column -> {
            TreeTableCell cell = prevFactory != null
                    ? (TreeTableCell) prevFactory.call(column)
                    : (TreeTableCell) TreeTableColumn.DEFAULT_CELL_FACTORY.call(column);
            if (cell != null) {
                cell.textProperty().addListener((obs, o, n) -> syncTreeCellTooltip(cell, (String) n));
                cell.itemProperty().addListener((obs, o, n) -> syncTreeCellTooltip(cell, cell.getText()));
            }
            return cell;
        });
    }

    private static void syncCellTooltip(TableCell<?, ?> cell, String text) {
        if (cell.isEmpty() || text == null || text.isBlank()) {
            cell.setTooltip(null);
            return;
        }
        Tooltip tip = cell.getTooltip();
        if (tip == null) {
            tip = TooltipHelper.configure(new Tooltip());
            cell.setTooltip(tip);
        }
        tip.setText(text.trim());
    }

    private static void syncTreeCellTooltip(TreeTableCell<?, ?> cell, String text) {
        if (cell.isEmpty() || text == null || text.isBlank()) {
            cell.setTooltip(null);
            return;
        }
        Tooltip tip = cell.getTooltip();
        if (tip == null) {
            tip = TooltipHelper.configure(new Tooltip());
            cell.setTooltip(tip);
        }
        tip.setText(text.trim());
    }
}

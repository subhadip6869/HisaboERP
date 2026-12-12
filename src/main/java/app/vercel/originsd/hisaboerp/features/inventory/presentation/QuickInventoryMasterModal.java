package app.vercel.originsd.hisaboerp.features.inventory.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Alt+C Secondary Inventory Master Creation modals for Stock Item, Godown, and Unit of Measure.
 */
public final class QuickInventoryMasterModal {

    private QuickInventoryMasterModal() {
    }

    public static Optional<StockItem> showCreateStockItem(ApplicationContext context, Window owner, Node returnFocusTarget) {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) return Optional.empty();
        InventoryMasterService service = serviceOpt.get();
        context.getFocusStack().push(returnFocusTarget);

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("Quick Stock Item Creation (Alt+C)");
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        TextField txtName = new TextField();
        txtName.setPromptText("Stock Item Name");
        ComboBox<UnitOfMeasure> cmbUnit = new ComboBox<>(FXCollections.observableArrayList(service.listUnits()));
        SearchableComboBoxSupport.install(cmbUnit, u -> u.symbol() + " (" + u.formalName() + ")");
        if (!cmbUnit.getItems().isEmpty()) cmbUnit.getSelectionModel().selectFirst();

        TextField txtHsn = new TextField();
        txtHsn.setPromptText("HSN / SAC");
        TextField txtGstRate = new TextField("18");
        TextField txtOpeningQty = new TextField("0");
        TextField txtOpeningRate = new TextField("0");
        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.addRow(0, new Label("Item Name *"), txtName);
        grid.addRow(1, new Label("Unit *"), cmbUnit);
        grid.addRow(2, new Label("HSN / SAC"), txtHsn);
        grid.addRow(3, new Label("GST Rate (%)"), txtGstRate);
        grid.addRow(4, new Label("Opening Qty"), txtOpeningQty);
        grid.addRow(5, new Label("Opening Rate"), txtOpeningRate);

        AtomicReference<StockItem> resultRef = new AtomicReference<>();
        Button btnSave = new Button("Create (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        Runnable save = () -> {
            try {
                Optional<UnitOfMeasure> unitOpt = SearchableComboBoxSupport.requireValidSelection(cmbUnit);
                if (unitOpt.isEmpty()) {
                    lblError.setText("Select a valid Unit.");
                    cmbUnit.requestFocus();
                    return;
                }
                BigDecimal gst = MoneyUtils.of(txtGstRate.getText());
                BigDecimal qty = MoneyUtils.of(txtOpeningQty.getText());
                BigDecimal rate = MoneyUtils.of(txtOpeningRate.getText());
                StockItem created = service.createStockItem(
                        txtName.getText(), null, unitOpt.get().id(),
                        txtHsn.getText(),
                        MoneyUtils.isPositive(gst) ? GstTaxability.TAXABLE : GstTaxability.EXEMPT,
                        gst, qty, rate
                );
                resultRef.set(created);
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };
        btnSave.setOnAction(e -> save.run());
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10, grid, lblError, new HBox(8, btnCancel, btnSave));
        root.setPadding(new Insets(14));
        Scene scene = new Scene(root, 430, 290);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                save.run();
                event.consume();
            }
        });
        dialog.setScene(scene);
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }

    public static Optional<Godown> showCreateGodown(ApplicationContext context, Window owner, Node returnFocusTarget) {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) return Optional.empty();
        InventoryMasterService service = serviceOpt.get();
        context.getFocusStack().push(returnFocusTarget);

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("Quick Godown Creation (Alt+C)");
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        TextField txtName = new TextField();
        txtName.setPromptText("Godown / Warehouse Name");
        TextField txtAddress = new TextField();
        txtAddress.setPromptText("Location / Address (optional)");
        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.addRow(0, new Label("Godown Name *"), txtName);
        grid.addRow(1, new Label("Address"), txtAddress);

        AtomicReference<Godown> resultRef = new AtomicReference<>();
        Button btnSave = new Button("Create (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        Runnable save = () -> {
            try {
                Godown created = service.getOrCreateGodown(txtName.getText(), txtAddress.getText());
                resultRef.set(created);
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };
        btnSave.setOnAction(e -> save.run());
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10, grid, lblError, new HBox(8, btnCancel, btnSave));
        root.setPadding(new Insets(14));
        Scene scene = new Scene(root, 380, 175);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER || (event.isControlDown() && event.getCode() == KeyCode.A)) {
                save.run();
                event.consume();
            }
        });
        dialog.setScene(scene);
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }

    public static Optional<UnitOfMeasure> showCreateUnit(ApplicationContext context, Window owner, Node returnFocusTarget) {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) return Optional.empty();
        InventoryMasterService service = serviceOpt.get();
        context.getFocusStack().push(returnFocusTarget);

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("Quick Unit Creation (Alt+C)");
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        TextField txtSymbol = new TextField();
        txtSymbol.setPromptText("e.g. Ltr, Mtr, Set");
        TextField txtFormal = new TextField();
        txtFormal.setPromptText("e.g. Litres");
        TextField txtDecimals = new TextField("2");
        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.addRow(0, new Label("Symbol *"), txtSymbol);
        grid.addRow(1, new Label("Formal Name"), txtFormal);
        grid.addRow(2, new Label("Decimal Places"), txtDecimals);

        AtomicReference<UnitOfMeasure> resultRef = new AtomicReference<>();
        Button btnSave = new Button("Create (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        Runnable save = () -> {
            try {
                int dec = Integer.parseInt(txtDecimals.getText().trim());
                UnitOfMeasure created = service.getOrCreateUnit(txtSymbol.getText(), txtFormal.getText(), null, dec);
                resultRef.set(created);
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };
        btnSave.setOnAction(e -> save.run());
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10, grid, lblError, new HBox(8, btnCancel, btnSave));
        root.setPadding(new Insets(14));
        Scene scene = new Scene(root, 370, 200);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                save.run();
                event.consume();
            }
        });
        dialog.setScene(scene);
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }
}

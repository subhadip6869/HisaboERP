package app.vercel.originsd.hisaboerp.features.inventory.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.util.List;
import java.util.Optional;

/**
 * Controller for Inventory Stock Items, Units, and HSN/SAC management.
 */
public class InventoryMasterController implements ViewLifecycle {

    @FXML private TableView<StockItem> tblItems;
    @FXML private TableColumn<StockItem, String> colItemName;
    @FXML private TableColumn<StockItem, String> colHsn;
    @FXML private TableColumn<StockItem, String> colGstRate;
    @FXML private TableColumn<StockItem, String> colUnit;
    @FXML private TableColumn<StockItem, String> colQty;
    @FXML private TableColumn<StockItem, String> colValue;
    @FXML private Label lblStatus;
    @FXML private Label lblFormTitle;
    @FXML private Button btnSaveItem;
    @FXML private Button btnCancelEdit;

    @FXML private TextField txtItemName;
    @FXML private ComboBox<UnitOfMeasure> cmbUnit;
    @FXML private TextField txtHsnCode;
    @FXML private TextField txtGstRate;
    @FXML private TextField txtOpeningQty;
    @FXML private TextField txtOpeningRate;

    private ApplicationContext context;
    private StockItem editingItem;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        colItemName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colHsn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().hsnSacCode() == null ? "-" : c.getValue().hsnSacCode()));
        colGstRate.setCellValueFactory(c -> new SimpleStringProperty(MoneyUtils.scaleDisplay(c.getValue().gstRate()).toPlainString() + "%"));
        colUnit.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().unitSymbol()));
        colQty.setCellValueFactory(c -> new SimpleStringProperty(MoneyUtils.scaleDisplay(c.getValue().currentQty()).toPlainString()));
        colValue.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().currentValue())));
        colValue.getStyleClass().add("money-cell");

        SearchableComboBoxSupport.install(cmbUnit, u -> u.symbol() + " (" + u.formalName() + ")");

        onRefresh();
    }

    @Override
    public void onShow() {
        onRefresh();
    }

    @Override
    public boolean hasUnsavedChanges() {
        return editingItem != null
                || (txtItemName.getText() != null && !txtItemName.getText().isBlank())
                || (txtHsnCode.getText() != null && !txtHsnCode.getText().isBlank());
    }

    @FXML
    private void onRefresh() {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            tblItems.setItems(FXCollections.emptyObservableList());
            return;
        }
        InventoryMasterService service = serviceOpt.get();
        List<UnitOfMeasure> units = service.listUnits();
        SearchableComboBoxSupport.setItems(cmbUnit, units);
        if (!units.isEmpty() && cmbUnit.getSelectionModel().isEmpty()) {
            cmbUnit.getSelectionModel().selectFirst();
        }
        tblItems.setItems(FXCollections.observableArrayList(service.listActiveItems()));
        lblStatus.setText("Loaded " + tblItems.getItems().size() + " stock items.");
    }

    @FXML
    private void onEditSelected() {
        StockItem selected = tblItems.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a stock item to edit.");
            return;
        }
        editingItem = selected;
        lblFormTitle.setText("Alter Stock Item: " + selected.name());
        btnSaveItem.setText("Update Stock Item");
        btnCancelEdit.setVisible(true);
        btnCancelEdit.setManaged(true);

        txtItemName.setText(selected.name());
        cmbUnit.getItems().stream()
                .filter(u -> u.id() == selected.unitId())
                .findFirst()
                .ifPresent(u -> cmbUnit.setValue(u));
        txtHsnCode.setText(selected.hsnSacCode() == null ? "" : selected.hsnSacCode());
        txtGstRate.setText(MoneyUtils.scaleDisplay(selected.gstRate()).toPlainString());
        txtOpeningQty.setText(MoneyUtils.scaleDisplay(selected.openingQty()).toPlainString());
        txtOpeningRate.setText(MoneyUtils.scaleDisplay(selected.openingRate()).toPlainString());
        txtOpeningQty.setDisable(true);
        txtOpeningRate.setDisable(true);
    }

    @FXML
    private void onCancelEdit() {
        editingItem = null;
        lblFormTitle.setText("Create Stock Item");
        btnSaveItem.setText("Save Stock Item");
        btnCancelEdit.setVisible(false);
        btnCancelEdit.setManaged(false);
        txtItemName.clear();
        txtHsnCode.clear();
        txtOpeningQty.setText("0");
        txtOpeningRate.setText("0.00");
        txtOpeningQty.setDisable(false);
        txtOpeningRate.setDisable(false);
    }

    @FXML
    private void onDeleteSelected() {
        StockItem selected = tblItems.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a stock item to delete.");
            return;
        }
        context.createInventoryMasterService().ifPresent(service -> {
            try {
                service.deleteStockItem(selected.id());
                onRefresh();
                lblStatus.setText("Deleted stock item: " + selected.name());
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    @FXML
    private void onSaveItem() {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            return;
        }
        Optional<UnitOfMeasure> unitOpt = SearchableComboBoxSupport.requireValidSelection(cmbUnit);
        if (unitOpt.isEmpty()) {
            lblStatus.setText("Select a valid Unit of Measure from the list.");
            cmbUnit.requestFocus();
            return;
        }
        UnitOfMeasure unit = unitOpt.get();
        try {
            if (editingItem != null) {
                StockItem updated = serviceOpt.get().updateStockItem(
                        editingItem.id(),
                        txtItemName.getText(),
                        unit.id(),
                        txtHsnCode.getText(),
                        GstTaxability.TAXABLE,
                        MoneyUtils.of(txtGstRate.getText())
                );
                onCancelEdit();
                onRefresh();
                lblStatus.setText("Updated stock item: " + updated.name());
            } else {
                StockItem created = serviceOpt.get().createStockItem(
                        txtItemName.getText(),
                        null,
                        unit.id(),
                        txtHsnCode.getText(),
                        GstTaxability.TAXABLE,
                        MoneyUtils.of(txtGstRate.getText()),
                        MoneyUtils.of(txtOpeningQty.getText()),
                        MoneyUtils.of(txtOpeningRate.getText())
                );
                txtItemName.clear();
                txtHsnCode.clear();
                txtOpeningQty.setText("0");
                txtOpeningRate.setText("0.00");
                onRefresh();
                lblStatus.setText("Created stock item: " + created.name());
            }
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }
}

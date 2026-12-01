package app.vercel.originsd.hisaboerp.features.inventory.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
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
public class InventoryMasterController {

    @FXML private TableView<StockItem> tblItems;
    @FXML private TableColumn<StockItem, String> colItemName;
    @FXML private TableColumn<StockItem, String> colHsn;
    @FXML private TableColumn<StockItem, String> colGstRate;
    @FXML private TableColumn<StockItem, String> colUnit;
    @FXML private TableColumn<StockItem, String> colQty;
    @FXML private TableColumn<StockItem, String> colValue;
    @FXML private Label lblStatus;

    @FXML private TextField txtItemName;
    @FXML private ComboBox<UnitOfMeasure> cmbUnit;
    @FXML private TextField txtHsnCode;
    @FXML private TextField txtGstRate;
    @FXML private TextField txtOpeningQty;
    @FXML private TextField txtOpeningRate;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        colItemName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colHsn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().hsnSacCode() == null ? "-" : c.getValue().hsnSacCode()));
        colGstRate.setCellValueFactory(c -> new SimpleStringProperty(MoneyUtils.scaleDisplay(c.getValue().gstRate()).toPlainString() + "%"));
        colUnit.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().unitSymbol()));
        colQty.setCellValueFactory(c -> new SimpleStringProperty(MoneyUtils.scaleDisplay(c.getValue().currentQty()).toPlainString()));
        colValue.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().currentValue())));
        colValue.getStyleClass().add("money-cell");

        cmbUnit.setConverter(new StringConverter<>() {
            @Override public String toString(UnitOfMeasure u) { return u == null ? "" : u.symbol() + " (" + u.formalName() + ")"; }
            @Override public UnitOfMeasure fromString(String s) { return null; }
        });

        onRefresh();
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
        cmbUnit.setItems(FXCollections.observableArrayList(units));
        if (!units.isEmpty() && cmbUnit.getSelectionModel().isEmpty()) {
            cmbUnit.getSelectionModel().selectFirst();
        }
        tblItems.setItems(FXCollections.observableArrayList(service.listActiveItems()));
        lblStatus.setText("Loaded " + tblItems.getItems().size() + " stock items.");
    }

    @FXML
    private void onCreateItem() {
        Optional<InventoryMasterService> serviceOpt = context.createInventoryMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            return;
        }
        UnitOfMeasure unit = cmbUnit.getValue();
        if (unit == null) {
            lblStatus.setText("Select a Unit of Measure.");
            return;
        }
        try {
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
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }
}

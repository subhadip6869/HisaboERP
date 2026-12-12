package app.vercel.originsd.hisaboerp.features.inventory.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService.StockItemSaveRequest;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.ItemType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository.GodownStockRow;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitConversionService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.reports.domain.OpenReportDrillDownEvent;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Controller for Inventory, Units &amp; HSN/SAC Masters.
 * Supports multi-view navigation (Stock Items, Stock Groups, Units of Measure, Godowns)
 * and an adaptive Goods/Service Stock Item form with alternate unit conversions.
 */
public class InventoryMasterController implements ViewLifecycle {

    private static final UnitOfMeasure NO_ALTERNATE_UNIT =
            new UnitOfMeasure(-1L, "None", "No Alternate Unit", "OTH", 0);
    private static final StockGroup ALL_GROUPS_FILTER =
            new StockGroup(-1L, "All Stock Groups", null, true);
    private static final List<String> STANDARD_UQC_CODES = List.of(
            "NOS", "PCS", "BOX", "PAC", "CTN", "DOZ", "SET", "PRS",
            "KGS", "GMS", "QTL", "MTS", "LTR", "MLT", "MTR", "CMS",
            "SQF", "SQM", "ROL", "BTL", "BAG", "OTH"
    );

    @FXML private BorderPane rootPane;
    @FXML private ToggleButton tbtnStockItems;
    @FXML private ToggleButton tbtnStockGroups;
    @FXML private ToggleButton tbtnUnits;
    @FXML private ToggleButton tbtnGodowns;

    @FXML private VBox paneStockItems;
    @FXML private VBox paneStockGroups;
    @FXML private VBox paneUnits;
    @FXML private VBox paneGodowns;

    // Stock Items view
    @FXML private TextField txtSearch;
    @FXML private ComboBox<StockGroup> cmbGroupFilter;
    @FXML private CheckBox chkLowStockOnly;
    @FXML private TableView<StockItem> tblItems;
    @FXML private TableColumn<StockItem, String> colItemName;
    @FXML private TableColumn<StockItem, String> colItemGroup;
    @FXML private TableColumn<StockItem, String> colItemHsn;
    @FXML private TableColumn<StockItem, String> colItemGst;
    @FXML private TableColumn<StockItem, String> colItemQty;
    @FXML private TableColumn<StockItem, String> colItemAvgCost;
    @FXML private TableColumn<StockItem, String> colItemValue;
    @FXML private Button btnViewStockLedger;
    @FXML private Button btnEditItem;
    @FXML private Button btnDeleteItem;
    @FXML private Button btnNewItemQuick;
    @FXML private Button btnRefresh;
    @FXML private Button btnNewItem;
    @FXML private Button btnSaveItem;
    @FXML private Label lblTotalItems;
    @FXML private Label lblLowStockCount;
    @FXML private Label lblTotalValuation;

    // Stock Groups view
    @FXML private TableView<StockGroup> tblGroups;
    @FXML private TableColumn<StockGroup, String> colGroupName;
    @FXML private TableColumn<StockGroup, String> colGroupParent;
    @FXML private TableColumn<StockGroup, String> colGroupHsn;
    @FXML private TableColumn<StockGroup, String> colGroupGst;
    @FXML private TableColumn<StockGroup, String> colGroupType;
    @FXML private Label lblGroupFormTitle;
    @FXML private TextField txtGroupName;
    @FXML private ComboBox<StockGroup> cmbParentGroup;
    @FXML private TextField txtGroupHsn;
    @FXML private TextField txtGroupGst;
    @FXML private Label lblGroupStatus;
    @FXML private Button btnDeleteGroup;

    // Units view
    @FXML private TableView<UnitOfMeasure> tblUnits;
    @FXML private TableColumn<UnitOfMeasure, String> colUnitSymbol;
    @FXML private TableColumn<UnitOfMeasure, String> colUnitFormal;
    @FXML private TableColumn<UnitOfMeasure, String> colUnitUqc;
    @FXML private TableColumn<UnitOfMeasure, String> colUnitDecimals;
    @FXML private TextField txtUnitSymbol;
    @FXML private TextField txtUnitFormalName;
    @FXML private ComboBox<String> cmbUnitUqc;
    @FXML private Spinner<Integer> spnUnitDecimals;
    @FXML private Label lblUnitStatus;
    @FXML private Button btnDeleteUnit;

    // Godowns view
    @FXML private TableView<Godown> tblGodowns;
    @FXML private TableColumn<Godown, String> colGodownName;
    @FXML private TableColumn<Godown, String> colGodownAddress;
    @FXML private Label lblGodownStockHeader;
    @FXML private TableView<GodownStockRow> tblGodownStock;
    @FXML private TableColumn<GodownStockRow, String> colGStockItem;
    @FXML private TableColumn<GodownStockRow, String> colGStockUnit;
    @FXML private TableColumn<GodownStockRow, String> colGStockQty;
    @FXML private Label lblGodownFormTitle;
    @FXML private TextField txtGodownName;
    @FXML private TextField txtGodownAddress;
    @FXML private Label lblGodownStatus;
    @FXML private Button btnDeleteGodown;

    // Right Panel: Adaptive Stock Item Form
    @FXML private Label lblFormMode;
    @FXML private RadioButton rbGoods;
    @FXML private RadioButton rbService;
    @FXML private TextField txtItemName;
    @FXML private TextField txtSkuBarcode;
    @FXML private ComboBox<StockGroup> cmbStockGroup;
    @FXML private ComboBox<UnitOfMeasure> cmbPrimaryUnit;
    @FXML private VBox boxAltUnitSelector;
    @FXML private ComboBox<UnitOfMeasure> cmbAlternateUnit;
    @FXML private HBox boxConversionRule;
    @FXML private TextField txtAltUnitQty;
    @FXML private Label lblAltUnitSym;
    @FXML private TextField txtBaseUnitQty;
    @FXML private Label lblBaseUnitSym;
    @FXML private ComboBox<GstTaxability> cmbTaxability;
    @FXML private TextField txtHsnSac;
    @FXML private TextField txtGstRate;
    @FXML private TextField txtCessRate;
    @FXML private VBox boxPricingReorder;
    @FXML private VBox boxStdPurchase;
    @FXML private TextField txtStdPurchaseRate;
    @FXML private TextField txtStdSellingRate;
    @FXML private VBox boxReorder;
    @FXML private TextField txtReorderLevel;
    @FXML private VBox boxOpeningStock;
    @FXML private TextField txtOpeningQty;
    @FXML private TextField txtOpeningRate;
    @FXML private Label lblOpeningValue;
    @FXML private ComboBox<Godown> cmbDefaultGodown;
    @FXML private Label lblFormStatus;

    private ApplicationContext context;
    private InventoryMasterService service;

    private Long editingItemId;
    private Long editingGroupId;
    private Long editingGodownId;
    private String cleanItemSnapshot = "";

    private List<StockGroup> cachedGroups = List.of();
    private List<UnitOfMeasure> cachedUnits = List.of();
    private List<Godown> cachedGodowns = List.of();

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        this.service = context.createInventoryMasterService().orElse(null);

        setupSegmentedToggle();
        setupItemTypeToggle();
        setupStockItemsTable();
        setupStockGroupsTable();
        setupUnitsTable();
        setupGodownsTables();
        setupFormControls();
        setupKeyboardNavigation();

        reloadAllData();
        resetItemFormToCreateMode();
        installTooltips();
    }

    private void installTooltips() {
        TableTooltipSupport.enableCellTooltips(tblItems);
        TableTooltipSupport.enableCellTooltips(tblGroups);
        TableTooltipSupport.enableCellTooltips(tblUnits);
        TableTooltipSupport.enableCellTooltips(tblGodowns);
        TableTooltipSupport.enableCellTooltips(tblGodownStock);

        TooltipHelper.installOnTextField(txtSearch, "Filter Stock Items by Name, SKU/Barcode, or HSN/SAC");
        TooltipHelper.bindDynamicValue(cmbGroupFilter, "Filter by Stock Group");
        TooltipHelper.install(chkLowStockOnly, "Show only Goods items at or below their Reorder Level");
        TooltipHelper.install(btnViewStockLedger, "Drill down into date-wise inward/outward Stock Ledger for selected item");
        TooltipHelper.install(btnEditItem, "Load selected item into the right-hand editor");
        TooltipHelper.install(btnDeleteItem, "Delete selected item (blocked if used in posted vouchers)");
        TooltipHelper.installWithShortcut(btnNewItemQuick, "Create New Stock Item", "Alt+C", "Reset form and focus Item Name");
        TooltipHelper.installWithShortcut(btnRefresh, "Refresh Inventory Masters", "F5", "Reload items, groups, units, and godowns");
        TooltipHelper.installWithShortcut(btnNewItem, "New / Cancel", "Esc", "Clear edits and return to Create mode");
        TooltipHelper.installWithShortcut(btnSaveItem, "Save Stock Item", "Ctrl+A", "Validate and save Stock Item to SQLite");

        TooltipHelper.bindDynamicValue(cmbStockGroup, "Select parent Stock Group");
        TooltipHelper.bindDynamicValue(cmbPrimaryUnit, "Select Primary / Base Unit");
        TooltipHelper.bindDynamicValue(cmbAlternateUnit, "Select optional Alternate Unit for dual-unit billing");
        TooltipHelper.bindDynamicValue(cmbDefaultGodown, "Select Default Godown / Warehouse");
        TooltipHelper.bindDynamicValue(cmbTaxability, "Select GST Taxability");
        TooltipHelper.bindDynamicText(lblFormMode);
        TooltipHelper.bindDynamicText(lblFormStatus);
        TooltipHelper.bindDynamicText(lblTotalItems);
        TooltipHelper.bindDynamicText(lblLowStockCount);
        TooltipHelper.bindDynamicText(lblTotalValuation);
    }

    @Override
    public void onShow() {
        reloadAllData();
        applyFeatureVisibility();
    }

    private void applyFeatureVisibility() {
        CompanyFeatures f = context.getActiveSession()
                .map(s -> CompanyFeatures.fromProfile(s.getProfile()))
                .orElse(CompanyFeatures.defaults());
        setVisibleAndManaged(tbtnGodowns, f.enableMultipleGodowns());
        if (!f.enableMultipleGodowns() && tbtnGodowns.isSelected()) {
            tbtnStockItems.setSelected(true);
            setVisibleAndManaged(paneStockItems, true);
            setVisibleAndManaged(paneGodowns, false);
        }
        setVisibleAndManaged(boxAltUnitSelector, f.enableAlternateUnits() && rbGoods.isSelected());
        if (!f.enableAlternateUnits()) {
            cmbAlternateUnit.setValue(NO_ALTERNATE_UNIT);
            setVisibleAndManaged(boxConversionRule, false);
        }
        cmbDefaultGodown.setDisable(!f.enableMultipleGodowns());
        cmbTaxability.setDisable(!f.enableGst());
        txtHsnSac.setDisable(!f.enableGst());
    }

    @Override
    public boolean hasUnsavedChanges() {
        return !Objects.equals(cleanItemSnapshot, captureFormSnapshot());
    }

    @Override
    public boolean handleEscapeAction() {
        if (editingItemId != null || hasUnsavedChanges()) {
            resetItemFormToCreateMode();
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Setup Methods
    // -------------------------------------------------------------------------

    private void setupSegmentedToggle() {
        ToggleGroup navGroup = new ToggleGroup();
        tbtnStockItems.setToggleGroup(navGroup);
        tbtnStockGroups.setToggleGroup(navGroup);
        tbtnUnits.setToggleGroup(navGroup);
        tbtnGodowns.setToggleGroup(navGroup);
        navGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null && oldT != null) {
                oldT.setSelected(true);
            }
        });
    }

    private void setupItemTypeToggle() {
        ToggleGroup typeGroup = new ToggleGroup();
        rbGoods.setToggleGroup(typeGroup);
        rbService.setToggleGroup(typeGroup);
        typeGroup.selectedToggleProperty().addListener((obs, o, n) -> applyItemTypeVisibility());
    }

    private void applyItemTypeVisibility() {
        boolean isGoods = rbGoods.isSelected();
        setVisibleAndManaged(boxAltUnitSelector, isGoods);
        setVisibleAndManaged(boxStdPurchase, isGoods);
        setVisibleAndManaged(boxReorder, isGoods);
        setVisibleAndManaged(boxOpeningStock, isGoods);
        if (!isGoods) {
            cmbAlternateUnit.setValue(NO_ALTERNATE_UNIT);
            setVisibleAndManaged(boxConversionRule, false);
        } else {
            updateConversionRuleVisibility();
        }
    }

    private void setupStockItemsTable() {
        tblItems.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        colItemName.setCellValueFactory(c -> {
            StockItem item = c.getValue();
            String prefix = item.isService() ? "[Service] " : (item.isLowStock() ? "[Low] " : "");
            return new SimpleStringProperty(prefix + item.name());
        });
        colItemName.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String val, boolean empty) {
                super.updateItem(val, empty);
                getStyleClass().removeAll("warning-text", "muted-label");
                if (empty || val == null) {
                    setText(null);
                    return;
                }
                setText(val);
                StockItem row = getTableRow() != null ? getTableRow().getItem() : null;
                if (row != null && row.isLowStock()) {
                    getStyleClass().add("warning-text");
                }
            }
        });
        colItemGroup.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().stockGroupName()));
        colItemHsn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().hsnSacCode()));
        colItemGst.setCellValueFactory(c -> new SimpleStringProperty(
                MoneyUtils.scaleDisplay(c.getValue().gstRate()).toPlainString() + "%"));
        colItemGst.getStyleClass().add("money-cell");
        colItemQty.setCellValueFactory(c -> {
            StockItem item = c.getValue();
            if (item.isService()) {
                return new SimpleStringProperty("—");
            }
            return new SimpleStringProperty(UnitConversionService.formatDualUnitQty(item.currentQty(), item));
        });
        colItemQty.getStyleClass().add("money-cell");
        colItemAvgCost.setCellValueFactory(c -> {
            StockItem item = c.getValue();
            if (item.isService()) {
                return new SimpleStringProperty("—");
            }
            return new SimpleStringProperty(IndianCurrencyFormatter.format(item.weightedAverageCost()));
        });
        colItemAvgCost.getStyleClass().add("money-cell");
        colItemValue.setCellValueFactory(c -> {
            StockItem item = c.getValue();
            if (item.isService()) {
                return new SimpleStringProperty("—");
            }
            return new SimpleStringProperty(IndianCurrencyFormatter.format(item.currentValue()));
        });
        colItemValue.getStyleClass().add("money-cell");

        tblItems.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            boolean hasSel = n != null;
            btnViewStockLedger.setDisable(!hasSel || n.isService());
            btnEditItem.setDisable(!hasSel);
            btnDeleteItem.setDisable(!hasSel);
        });
        tblItems.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2 && tblItems.getSelectionModel().getSelectedItem() != null) {
                onEditSelectedItem();
            }
        });
        tblItems.setOnKeyPressed(ev -> {
            if (ev.getCode() == KeyCode.ENTER && tblItems.getSelectionModel().getSelectedItem() != null) {
                onEditSelectedItem();
                ev.consume();
            }
        });

        txtSearch.textProperty().addListener((obs, o, n) -> refreshItemsTable());
        cmbGroupFilter.valueProperty().addListener((obs, o, n) -> refreshItemsTable());
        chkLowStockOnly.selectedProperty().addListener((obs, o, n) -> refreshItemsTable());
    }

    private void setupStockGroupsTable() {
        tblGroups.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colGroupName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGroupParent.setCellValueFactory(c -> new SimpleStringProperty(findGroupName(c.getValue().parentId())));
        colGroupHsn.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().defaultHsnSac() == null ? "" : c.getValue().defaultHsnSac()));
        colGroupGst.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().defaultGstRate() == null ? "" : MoneyUtils.scaleDisplay(c.getValue().defaultGstRate()).toPlainString() + "%"));
        colGroupType.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().systemDefault() ? "System" : "Custom"));

        tblGroups.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == null) {
                btnDeleteGroup.setDisable(true);
                return;
            }
            editingGroupId = n.id();
            lblGroupFormTitle.setText("Edit Stock Group: " + n.name());
            txtGroupName.setText(n.name());
            cmbParentGroup.setValue(findGroupById(n.parentId()));
            txtGroupHsn.setText(n.defaultHsnSac() == null ? "" : n.defaultHsnSac());
            txtGroupGst.setText(n.defaultGstRate() == null ? "" : MoneyUtils.scaleDisplay(n.defaultGstRate()).toPlainString());
            btnDeleteGroup.setDisable(n.systemDefault());
        });
    }

    private void setupUnitsTable() {
        tblUnits.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colUnitSymbol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().symbol()));
        colUnitFormal.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().formalName()));
        colUnitUqc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().uqcCode()));
        colUnitDecimals.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().decimalPlaces())));

        cmbUnitUqc.setItems(FXCollections.observableArrayList(STANDARD_UQC_CODES));
        cmbUnitUqc.setValue("NOS");
        spnUnitDecimals.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 4, 0));

        tblUnits.getSelectionModel().selectedItemProperty().addListener((obs, o, n) ->
                btnDeleteUnit.setDisable(n == null));
    }

    private void setupGodownsTables() {
        tblGodowns.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colGodownName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGodownAddress.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().address() == null ? "" : c.getValue().address()));

        tblGodownStock.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colGStockItem.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().itemName()));
        colGStockUnit.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().unitSymbol()));
        colGStockQty.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().qty().stripTrailingZeros().toPlainString()));
        colGStockQty.getStyleClass().add("money-cell");

        tblGodowns.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == null) {
                btnDeleteGodown.setDisable(true);
                tblGodownStock.getItems().clear();
                lblGodownStockHeader.setText("Stock Quantities in Selected Godown");
                return;
            }
            editingGodownId = n.id();
            lblGodownFormTitle.setText("Edit Godown: " + n.name());
            txtGodownName.setText(n.name());
            txtGodownAddress.setText(n.address() == null ? "" : n.address());
            btnDeleteGodown.setDisable("Main Location".equalsIgnoreCase(n.name()));
            lblGodownStockHeader.setText("Stock Quantities in " + n.name());
            if (service != null) {
                tblGodownStock.setItems(FXCollections.observableArrayList(service.getGodownStockSummary(n.id())));
            }
        });
    }

    private void setupFormControls() {
        SearchableComboBoxSupport.install(cmbStockGroup, StockGroup::name);
        SearchableComboBoxSupport.install(cmbPrimaryUnit, u -> u.symbol() + " (" + u.formalName() + ")");
        SearchableComboBoxSupport.install(cmbAlternateUnit, u -> u == NO_ALTERNATE_UNIT
                ? "None" : u.symbol() + " (" + u.formalName() + ")");
        SearchableComboBoxSupport.install(cmbDefaultGodown, Godown::name);

        cmbGroupFilter.setConverter(new StringConverter<>() {
            @Override public String toString(StockGroup g) { return g == null ? "All Stock Groups" : g.name(); }
            @Override public StockGroup fromString(String s) { return null; }
        });
        cmbParentGroup.setConverter(new StringConverter<>() {
            @Override public String toString(StockGroup g) { return g == null ? "(Root)" : g.name(); }
            @Override public StockGroup fromString(String s) { return null; }
        });

        cmbTaxability.setItems(FXCollections.observableArrayList(GstTaxability.values()));
        cmbTaxability.setValue(GstTaxability.TAXABLE);
        cmbTaxability.valueProperty().addListener((obs, o, n) -> {
            boolean taxable = n == null || n == GstTaxability.TAXABLE;
            txtGstRate.setDisable(!taxable);
            txtCessRate.setDisable(!taxable);
            if (!taxable) {
                txtGstRate.setText("0.00");
                txtCessRate.setText("0.00");
            }
        });

        cmbStockGroup.valueProperty().addListener((obs, o, n) -> {
            if (editingItemId == null && n != null) {
                if (txtHsnSac.getText().isBlank() && n.defaultHsnSac() != null && !n.defaultHsnSac().isBlank()) {
                    txtHsnSac.setText(n.defaultHsnSac());
                }
                if (n.defaultGstRate() != null && n.defaultGstRate().compareTo(BigDecimal.ZERO) > 0) {
                    txtGstRate.setText(MoneyUtils.scaleDisplay(n.defaultGstRate()).toPlainString());
                }
            }
        });

        cmbPrimaryUnit.valueProperty().addListener((obs, o, n) -> updateConversionRuleVisibility());
        cmbAlternateUnit.valueProperty().addListener((obs, o, n) -> updateConversionRuleVisibility());

        txtOpeningQty.textProperty().addListener((obs, o, n) -> updateOpeningValuePreview());
        txtOpeningRate.textProperty().addListener((obs, o, n) -> updateOpeningValuePreview());
    }

    private void updateConversionRuleVisibility() {
        UnitOfMeasure primary = cmbPrimaryUnit.getValue();
        UnitOfMeasure alt = cmbAlternateUnit.getValue();
        boolean show = rbGoods.isSelected()
                && alt != null
                && alt != NO_ALTERNATE_UNIT
                && primary != null
                && alt.id() != primary.id();
        setVisibleAndManaged(boxConversionRule, show);
        if (show) {
            lblAltUnitSym.setText(alt.symbol());
            lblBaseUnitSym.setText(primary.symbol());
        }
    }

    private void updateOpeningValuePreview() {
        BigDecimal qty = parseDecimalOrZero(txtOpeningQty.getText());
        BigDecimal rate = parseDecimalOrZero(txtOpeningRate.getText());
        BigDecimal val = MoneyUtils.scaleDisplay(qty.multiply(rate));
        lblOpeningValue.setText(IndianCurrencyFormatter.format(val));
    }

    private void setupKeyboardNavigation() {
        rootPane.getProperties().put("hisaboerp.customEnterNavigation", Boolean.TRUE);
        rootPane.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && isFormInputNode(event.getTarget())) {
                if (event.getTarget() instanceof Node node) {
                    moveFocusToNextVisibleInput(node);
                    event.consume();
                }
            } else if (event.getCode() == KeyCode.A && event.isControlDown() && !event.isAltDown()) {
                onSaveItem();
                event.consume();
            } else if (event.getCode() == KeyCode.F5) {
                onRefresh();
                event.consume();
            } else if (event.getCode() == KeyCode.C && event.isAltDown() && !event.isControlDown()) {
                if (event.getTarget() == cmbStockGroup || isDescendant(cmbStockGroup, event.getTarget())) {
                    onQuickAddGroup();
                } else if (event.getTarget() == cmbPrimaryUnit || isDescendant(cmbPrimaryUnit, event.getTarget())) {
                    onQuickAddUnit();
                } else {
                    onNewItem();
                    txtItemName.requestFocus();
                }
                event.consume();
            }
        });
    }

    // -------------------------------------------------------------------------
    // Data Reloading
    // -------------------------------------------------------------------------

    private void reloadAllData() {
        if (service == null) {
            return;
        }
        cachedGroups = service.listStockGroups();
        cachedUnits = service.listUnits();
        cachedGodowns = service.listGodowns();

        StockGroup prevFilter = cmbGroupFilter.getValue();
        List<StockGroup> filterOptions = new ArrayList<>();
        filterOptions.add(ALL_GROUPS_FILTER);
        filterOptions.addAll(cachedGroups);
        cmbGroupFilter.setItems(FXCollections.observableArrayList(filterOptions));
        cmbGroupFilter.setValue(prevFilter != null ? prevFilter : ALL_GROUPS_FILTER);

        StockGroup prevGroup = cmbStockGroup.getValue();
        SearchableComboBoxSupport.setItems(cmbStockGroup, cachedGroups);
        if (prevGroup != null) {
            cmbStockGroup.setValue(findGroupById(prevGroup.id()));
        } else if (!cachedGroups.isEmpty()) {
            cmbStockGroup.setValue(cachedGroups.getFirst());
        }

        cmbParentGroup.setItems(FXCollections.observableArrayList(cachedGroups));

        UnitOfMeasure prevPrimary = cmbPrimaryUnit.getValue();
        SearchableComboBoxSupport.setItems(cmbPrimaryUnit, cachedUnits);
        if (prevPrimary != null) {
            cmbPrimaryUnit.setValue(findUnitById(prevPrimary.id()));
        } else if (!cachedUnits.isEmpty()) {
            cmbPrimaryUnit.setValue(cachedUnits.getFirst());
        }

        List<UnitOfMeasure> altOptions = new ArrayList<>();
        altOptions.add(NO_ALTERNATE_UNIT);
        altOptions.addAll(cachedUnits);
        UnitOfMeasure prevAlt = cmbAlternateUnit.getValue();
        SearchableComboBoxSupport.setItems(cmbAlternateUnit, altOptions);
        cmbAlternateUnit.setValue(prevAlt != null && prevAlt != NO_ALTERNATE_UNIT
                ? findUnitById(prevAlt.id()) : NO_ALTERNATE_UNIT);

        Godown prevGodown = cmbDefaultGodown.getValue();
        SearchableComboBoxSupport.setItems(cmbDefaultGodown, cachedGodowns);
        if (prevGodown != null) {
            cmbDefaultGodown.setValue(findGodownById(prevGodown.id()));
        } else if (!cachedGodowns.isEmpty()) {
            cmbDefaultGodown.setValue(cachedGodowns.getFirst());
        }

        tblGroups.setItems(FXCollections.observableArrayList(cachedGroups));
        tblUnits.setItems(FXCollections.observableArrayList(cachedUnits));
        tblGodowns.setItems(FXCollections.observableArrayList(cachedGodowns));

        refreshItemsTable();
    }

    private void refreshItemsTable() {
        if (service == null) {
            return;
        }
        StockGroup filterGroup = cmbGroupFilter.getValue();
        Long groupIdFilter = (filterGroup == null || filterGroup.id() <= 0) ? null : filterGroup.id();
        List<StockItem> rows = service.filterItems(
                txtSearch.getText(),
                groupIdFilter,
                chkLowStockOnly.isSelected()
        );
        tblItems.setItems(FXCollections.observableArrayList(rows));

        List<StockItem> allActive = service.listActiveItems();
        long lowStockCount = allActive.stream().filter(StockItem::isLowStock).count();
        BigDecimal totalValuation = allActive.stream()
                .filter(i -> !i.isService())
                .map(StockItem::currentValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        lblTotalItems.setText("Active Items: " + allActive.size());
        lblLowStockCount.setText("Low Stock: " + lowStockCount);
        lblTotalValuation.setText("Closing Stock Value: " + IndianCurrencyFormatter.format(totalValuation));
    }

    // -------------------------------------------------------------------------
    // Segmented View Switcher
    // -------------------------------------------------------------------------

    @FXML
    public void onSwitchViewTab(ActionEvent event) {
        Object src = event.getSource();
        setVisibleAndManaged(paneStockItems, src == tbtnStockItems);
        setVisibleAndManaged(paneStockGroups, src == tbtnStockGroups);
        setVisibleAndManaged(paneUnits, src == tbtnUnits);
        setVisibleAndManaged(paneGodowns, src == tbtnGodowns);
    }

    @FXML
    public void onRefresh() {
        reloadAllData();
        setStatus(lblFormStatus, "Refreshed inventory masters.", false);
    }

    // -------------------------------------------------------------------------
    // Stock Item Form Actions
    // -------------------------------------------------------------------------

    @FXML
    public void onNewItem() {
        resetItemFormToCreateMode();
    }

    @FXML
    public void onEditSelectedItem() {
        StockItem selected = tblItems.getSelectionModel().getSelectedItem();
        if (selected != null) {
            populateFormForEdit(selected);
        }
    }

    @FXML
    public void onViewStockLedger() {
        StockItem selected = tblItems.getSelectionModel().getSelectedItem();
        if (selected == null || selected.isService()) {
            return;
        }
        FinancialYear fy = FinancialYear.current();
        context.getEventBus().publish(new OpenReportDrillDownEvent(
                ReportType.ITEM_STOCK_LEDGER, selected.id(), fy.getStartDate(), fy.getEndDate()));
    }

    @FXML
    public void onDeleteSelectedItem() {
        StockItem selected = tblItems.getSelectionModel().getSelectedItem();
        if (selected == null || service == null) {
            return;
        }
        try {
            service.deleteStockItem(selected.id());
            if (Objects.equals(editingItemId, selected.id())) {
                resetItemFormToCreateMode();
            }
            reloadAllData();
            setStatus(lblFormStatus, "Deleted item '" + selected.name() + "'.", false);
        } catch (Exception ex) {
            setStatus(lblFormStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onSaveItem() {
        if (service == null) {
            return;
        }
        try {
            ItemType itemType = rbService.isSelected() ? ItemType.SERVICE : ItemType.GOODS;
            StockGroup group = cmbStockGroup.getValue();
            UnitOfMeasure primaryUnit = cmbPrimaryUnit.getValue();
            UnitOfMeasure altUnit = cmbAlternateUnit.getValue();
            Long altUnitId = (itemType == ItemType.GOODS && altUnit != null && altUnit != NO_ALTERNATE_UNIT
                    && primaryUnit != null && altUnit.id() != primaryUnit.id())
                    ? altUnit.id() : null;

            Godown defaultGodown = cmbDefaultGodown.getValue();

            StockItemSaveRequest req = new StockItemSaveRequest(
                    itemType,
                    txtItemName.getText(),
                    txtSkuBarcode.getText(),
                    group != null ? group.id() : null,
                    primaryUnit != null ? primaryUnit.id() : 0L,
                    altUnitId,
                    parseDecimalOrOne(txtAltUnitQty.getText()),
                    parseDecimalOrOne(txtBaseUnitQty.getText()),
                    cmbTaxability.getValue(),
                    txtHsnSac.getText(),
                    parseDecimalOrZero(txtGstRate.getText()),
                    parseDecimalOrZero(txtCessRate.getText()),
                    parseDecimalOrZero(txtStdPurchaseRate.getText()),
                    parseDecimalOrZero(txtStdSellingRate.getText()),
                    parseDecimalOrZero(txtReorderLevel.getText()),
                    parseDecimalOrZero(txtOpeningQty.getText()),
                    parseDecimalOrZero(txtOpeningRate.getText()),
                    defaultGodown != null ? defaultGodown.id() : null
            );

            StockItem saved;
            if (editingItemId == null) {
                saved = service.createStockItem(req);
                setStatus(lblFormStatus, "Saved Stock Item '" + saved.name() + "'.", false);
            } else {
                saved = service.updateStockItem(editingItemId, req);
                setStatus(lblFormStatus, "Updated Stock Item '" + saved.name() + "'.", false);
            }
            reloadAllData();
            resetItemFormToCreateMode();
        } catch (Exception ex) {
            setStatus(lblFormStatus, ex.getMessage(), true);
        }
    }

    @FXML public void onGstPreset0() { applyGstPreset("0"); }
    @FXML public void onGstPreset5() { applyGstPreset("5"); }
    @FXML public void onGstPreset12() { applyGstPreset("12"); }
    @FXML public void onGstPreset18() { applyGstPreset("18"); }
    @FXML public void onGstPreset28() { applyGstPreset("28"); }

    private void applyGstPreset(String rate) {
        cmbTaxability.setValue(GstTaxability.TAXABLE);
        txtGstRate.setText(rate);
    }

    @FXML
    public void onQuickAddGroup() {
        if (service == null) return;
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Quick Create Stock Group");
        dialog.setHeaderText("Create a new Stock Group under Primary");
        dialog.setContentText("Group Name:");
        dialog.showAndWait().ifPresent(name -> {
            if (!name.isBlank()) {
                try {
                    StockGroup created = service.getOrCreateStockGroup(name.trim(), null, null, null);
                    reloadAllData();
                    cmbStockGroup.setValue(findGroupById(created.id()));
                } catch (Exception ex) {
                    setStatus(lblFormStatus, ex.getMessage(), true);
                }
            }
        });
    }

    @FXML
    public void onQuickAddUnit() {
        if (service == null) return;
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Quick Create Unit");
        dialog.setHeaderText("Create a custom Simple Unit (e.g. Tin)");
        dialog.setContentText("Unit Symbol:");
        dialog.showAndWait().ifPresent(sym -> {
            if (!sym.isBlank()) {
                try {
                    UnitOfMeasure created = service.getOrCreateUnit(sym.trim(), sym.trim(), "OTH", 2);
                    reloadAllData();
                    cmbPrimaryUnit.setValue(findUnitById(created.id()));
                } catch (Exception ex) {
                    setStatus(lblFormStatus, ex.getMessage(), true);
                }
            }
        });
    }

    private void populateFormForEdit(StockItem item) {
        editingItemId = item.id();
        lblFormMode.setText("Edit Stock Item: " + item.name());
        lblFormMode.getStyleClass().removeAll("voucher-badge-receipt", "voucher-badge-payment");
        lblFormMode.getStyleClass().add("voucher-badge-payment");

        if (item.isService()) {
            rbService.setSelected(true);
        } else {
            rbGoods.setSelected(true);
        }
        applyItemTypeVisibility();

        txtItemName.setText(item.name());
        txtSkuBarcode.setText(item.skuBarcode() == null ? "" : item.skuBarcode());
        cmbStockGroup.setValue(findGroupById(item.stockGroupId()));
        cmbPrimaryUnit.setValue(findUnitById(item.unitId()));
        cmbAlternateUnit.setValue(item.alternateUnitId() != null
                ? findUnitById(item.alternateUnitId()) : NO_ALTERNATE_UNIT);
        txtAltUnitQty.setText(item.altUnitQty().stripTrailingZeros().toPlainString());
        txtBaseUnitQty.setText(item.baseUnitQty().stripTrailingZeros().toPlainString());
        updateConversionRuleVisibility();

        cmbTaxability.setValue(item.gstTaxability());
        txtHsnSac.setText(item.hsnSacCode() == null ? "" : item.hsnSacCode());
        txtGstRate.setText(MoneyUtils.scaleDisplay(item.gstRate()).toPlainString());
        txtCessRate.setText(MoneyUtils.scaleDisplay(item.cessRate()).toPlainString());

        txtStdPurchaseRate.setText(MoneyUtils.scaleDisplay(item.stdPurchaseRate()).toPlainString());
        txtStdSellingRate.setText(MoneyUtils.scaleDisplay(item.stdSellingRate()).toPlainString());
        txtReorderLevel.setText(item.reorderLevel().stripTrailingZeros().toPlainString());

        txtOpeningQty.setText(item.openingQty().stripTrailingZeros().toPlainString());
        txtOpeningRate.setText(item.openingRate().setScale(2, RoundingMode.HALF_UP).toPlainString());
        updateOpeningValuePreview();
        cmbDefaultGodown.setValue(findGodownById(item.defaultGodownId()));

        cleanItemSnapshot = captureFormSnapshot();
        lblFormStatus.setText("");
    }

    private void resetItemFormToCreateMode() {
        editingItemId = null;
        lblFormMode.setText("Create New Stock Item");
        lblFormMode.getStyleClass().removeAll("voucher-badge-receipt", "voucher-badge-payment");
        lblFormMode.getStyleClass().add("voucher-badge-receipt");

        rbGoods.setSelected(true);
        applyItemTypeVisibility();

        txtItemName.clear();
        txtSkuBarcode.clear();
        if (!cachedGroups.isEmpty()) {
            cmbStockGroup.setValue(cachedGroups.getFirst());
        }
        if (!cachedUnits.isEmpty()) {
            cmbPrimaryUnit.setValue(cachedUnits.getFirst());
        }
        cmbAlternateUnit.setValue(NO_ALTERNATE_UNIT);
        txtAltUnitQty.setText("1");
        txtBaseUnitQty.setText("1");
        updateConversionRuleVisibility();

        cmbTaxability.setValue(GstTaxability.TAXABLE);
        txtHsnSac.clear();
        txtGstRate.setText("18");
        txtCessRate.setText("0.00");

        txtStdPurchaseRate.setText("0.00");
        txtStdSellingRate.setText("0.00");
        txtReorderLevel.setText("0");

        txtOpeningQty.setText("0");
        txtOpeningRate.setText("0.00");
        updateOpeningValuePreview();
        if (!cachedGodowns.isEmpty()) {
            cmbDefaultGodown.setValue(cachedGodowns.getFirst());
        }

        cleanItemSnapshot = captureFormSnapshot();
    }

    // -------------------------------------------------------------------------
    // Stock Groups, Units, and Godowns CRUD
    // -------------------------------------------------------------------------

    @FXML
    public void onNewGroup() {
        editingGroupId = null;
        lblGroupFormTitle.setText("Create Stock Group");
        txtGroupName.clear();
        cmbParentGroup.setValue(cachedGroups.isEmpty() ? null : cachedGroups.getFirst());
        txtGroupHsn.clear();
        txtGroupGst.clear();
        btnDeleteGroup.setDisable(true);
        lblGroupStatus.setText("");
    }

    @FXML
    public void onSaveGroup() {
        if (service == null) return;
        try {
            StockGroup parent = cmbParentGroup.getValue();
            BigDecimal gst = txtGroupGst.getText().isBlank() ? null : new BigDecimal(txtGroupGst.getText().trim());
            if (editingGroupId == null) {
                service.getOrCreateStockGroup(txtGroupName.getText(), parent != null ? parent.id() : null,
                        txtGroupHsn.getText(), gst);
                setStatus(lblGroupStatus, "Saved Stock Group.", false);
            } else {
                service.updateStockGroup(editingGroupId, txtGroupName.getText(),
                        parent != null ? parent.id() : null, txtGroupHsn.getText(), gst);
                setStatus(lblGroupStatus, "Updated Stock Group.", false);
            }
            reloadAllData();
            onNewGroup();
        } catch (Exception ex) {
            setStatus(lblGroupStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onDeleteGroup() {
        if (service == null || editingGroupId == null) return;
        try {
            service.deleteStockGroup(editingGroupId);
            reloadAllData();
            onNewGroup();
            setStatus(lblGroupStatus, "Deleted Stock Group.", false);
        } catch (Exception ex) {
            setStatus(lblGroupStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onSaveUnit() {
        if (service == null) return;
        try {
            String uqc = cmbUnitUqc.getEditor().getText().isBlank()
                    ? cmbUnitUqc.getValue() : cmbUnitUqc.getEditor().getText();
            service.getOrCreateUnit(txtUnitSymbol.getText(), txtUnitFormalName.getText(),
                    uqc, spnUnitDecimals.getValue());
            txtUnitSymbol.clear();
            txtUnitFormalName.clear();
            reloadAllData();
            setStatus(lblUnitStatus, "Saved Unit of Measure.", false);
        } catch (Exception ex) {
            setStatus(lblUnitStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onDeleteUnit() {
        UnitOfMeasure selected = tblUnits.getSelectionModel().getSelectedItem();
        if (service == null || selected == null) return;
        try {
            service.deleteUnit(selected.id());
            reloadAllData();
            setStatus(lblUnitStatus, "Deleted Unit '" + selected.symbol() + "'.", false);
        } catch (Exception ex) {
            setStatus(lblUnitStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onNewGodown() {
        editingGodownId = null;
        lblGodownFormTitle.setText("Create Godown / Warehouse");
        txtGodownName.clear();
        txtGodownAddress.clear();
        btnDeleteGodown.setDisable(true);
        lblGodownStatus.setText("");
    }

    @FXML
    public void onSaveGodown() {
        if (service == null) return;
        try {
            if (editingGodownId == null) {
                service.getOrCreateGodown(txtGodownName.getText(), txtGodownAddress.getText());
                setStatus(lblGodownStatus, "Saved Godown.", false);
            } else {
                service.updateGodown(editingGodownId, txtGodownName.getText(), txtGodownAddress.getText());
                setStatus(lblGodownStatus, "Updated Godown.", false);
            }
            reloadAllData();
            onNewGodown();
        } catch (Exception ex) {
            setStatus(lblGodownStatus, ex.getMessage(), true);
        }
    }

    @FXML
    public void onDeleteGodown() {
        if (service == null || editingGodownId == null) return;
        try {
            service.deleteGodown(editingGodownId);
            reloadAllData();
            onNewGodown();
            setStatus(lblGodownStatus, "Deleted Godown.", false);
        } catch (Exception ex) {
            setStatus(lblGodownStatus, ex.getMessage(), true);
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String captureFormSnapshot() {
        return String.join("|",
                String.valueOf(editingItemId),
                rbService.isSelected() ? "S" : "G",
                safeStr(txtItemName.getText()),
                safeStr(txtSkuBarcode.getText()),
                cmbStockGroup.getValue() != null ? String.valueOf(cmbStockGroup.getValue().id()) : "",
                cmbPrimaryUnit.getValue() != null ? String.valueOf(cmbPrimaryUnit.getValue().id()) : "",
                cmbAlternateUnit.getValue() != null ? String.valueOf(cmbAlternateUnit.getValue().id()) : "",
                safeStr(txtAltUnitQty.getText()),
                safeStr(txtBaseUnitQty.getText()),
                cmbTaxability.getValue() != null ? cmbTaxability.getValue().name() : "",
                safeStr(txtHsnSac.getText()),
                safeStr(txtGstRate.getText()),
                safeStr(txtCessRate.getText()),
                safeStr(txtStdPurchaseRate.getText()),
                safeStr(txtStdSellingRate.getText()),
                safeStr(txtReorderLevel.getText()),
                safeStr(txtOpeningQty.getText()),
                safeStr(txtOpeningRate.getText()),
                cmbDefaultGodown.getValue() != null ? String.valueOf(cmbDefaultGodown.getValue().id()) : ""
        );
    }

    private void moveFocusToNextVisibleInput(Node current) {
        List<Node> focusOrder = List.of(
                txtItemName, txtSkuBarcode, cmbStockGroup,
                cmbPrimaryUnit, cmbAlternateUnit, txtAltUnitQty, txtBaseUnitQty,
                cmbTaxability, txtHsnSac, txtGstRate, txtCessRate,
                txtStdPurchaseRate, txtStdSellingRate, txtReorderLevel,
                txtOpeningQty, txtOpeningRate, cmbDefaultGodown
        );
        int idx = -1;
        for (int i = 0; i < focusOrder.size(); i++) {
            Node n = focusOrder.get(i);
            if (n == current || isDescendant(n, current)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        for (int i = idx + 1; i < focusOrder.size(); i++) {
            Node candidate = focusOrder.get(i);
            if (isNodeEffectivelyVisible(candidate) && !candidate.isDisabled()) {
                candidate.requestFocus();
                return;
            }
        }
        onSaveItem();
    }

    private static boolean isNodeEffectivelyVisible(Node node) {
        Node cur = node;
        while (cur != null) {
            if (!cur.isVisible() || !cur.isManaged()) return false;
            cur = cur.getParent();
        }
        return true;
    }

    private static boolean isFormInputNode(Object target) {
        if (!(target instanceof Node node)) return false;
        Node cur = node;
        while (cur != null) {
            if (cur instanceof TextInputControl || cur instanceof ComboBox<?>) {
                return true;
            }
            cur = cur.getParent();
        }
        return false;
    }

    private static boolean isDescendant(Node parent, Object target) {
        if (!(target instanceof Node node)) return false;
        Node cur = node;
        while (cur != null) {
            if (cur == parent) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static void setVisibleAndManaged(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private StockGroup findGroupById(Long id) {
        if (id == null) return null;
        return cachedGroups.stream().filter(g -> g.id() == id).findFirst().orElse(null);
    }

    private String findGroupName(Long id) {
        StockGroup g = findGroupById(id);
        return g == null ? "" : g.name();
    }

    private UnitOfMeasure findUnitById(long id) {
        return cachedUnits.stream().filter(u -> u.id() == id).findFirst().orElse(null);
    }

    private Godown findGodownById(Long id) {
        if (id == null) return null;
        return cachedGodowns.stream().filter(g -> g.id() == id).findFirst().orElse(null);
    }

    private static BigDecimal parseDecimalOrZero(String text) {
        if (text == null || text.isBlank()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private static BigDecimal parseDecimalOrOne(String text) {
        if (text == null || text.isBlank()) return BigDecimal.ONE;
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException ex) {
            return BigDecimal.ONE;
        }
    }

    private static String safeStr(String s) {
        return s == null ? "" : s.trim();
    }

    private static void setStatus(Label label, String msg, boolean error) {
        label.setText(msg);
        label.getStyleClass().removeAll("negative-text", "positive-text");
        label.getStyleClass().add(error ? "negative-text" : "positive-text");
    }
}

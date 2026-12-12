package app.vercel.originsd.hisaboerp.features.accounts.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutKey;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutRegistry;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService.LedgerSaveRequest;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.statutory.domain.TdsSection;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository.LedgerVoucherStats;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.BalanceResult;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.LedgerFormCategory;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.OpeningBalanceSummary;
import app.vercel.originsd.hisaboerp.features.reports.domain.OpenReportDrillDownEvent;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator.GstinDetails;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Dual-view Chart of Accounts &amp; Adaptive Ledger Master controller:
 * Ledgers | Account Groups | Collapsible Hierarchy Tree + Live Opening Balance Summary
 * + Context-Sensitive Ledger Creation / Alteration Form.
 */
public class AccountsMasterController implements ViewLifecycle {

    private static final String CUSTOM_ENTER_KEY = "hisaboerp.customEnterNavigation";

    private record GroupFilterOption(Long groupId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    public record CoaTreeNode(
            String name,
            String kind,
            BigDecimal openingAmount,
            DrCr openingSide,
            BigDecimal currentAmount,
            DrCr currentSide,
            boolean isLedger,
            Ledger ledger
    ) {
        String formattedOpening() {
            if (MoneyUtils.isZero(openingAmount) && !isLedger) {
                return "";
            }
            return "₹ " + IndianCurrencyFormatter.formatWithDrCr(openingAmount, openingSide);
        }

        String formattedCurrent() {
            return "₹ " + IndianCurrencyFormatter.formatWithDrCr(currentAmount, currentSide);
        }
    }

    @FXML private ToggleGroup coaModeToggleGroup;
    @FXML private ToggleButton tglLedgersView;
    @FXML private ToggleButton tglGroupsView;
    @FXML private ToggleButton tglTreeView;
    @FXML private ToggleButton tglCostCentresView;

    @FXML private VBox ledgersPane;
    @FXML private TextField txtSearchLedger;
    @FXML private ComboBox<GroupFilterOption> cmbFilterGroup;
    @FXML private Button btnViewStatement;
    @FXML private Button btnEditLedger;
    @FXML private Button btnDeleteLedger;
    @FXML private TableView<Ledger> tblLedgers;
    @FXML private TableColumn<Ledger, String> colLedgerName;
    @FXML private TableColumn<Ledger, String> colGroup;
    @FXML private TableColumn<Ledger, String> colOpeningBalance;
    @FXML private TableColumn<Ledger, String> colCurrentBalance;
    @FXML private TableColumn<Ledger, String> colGstin;

    @FXML private VBox groupsPane;
    @FXML private TextField txtSearchGroup;
    @FXML private Button btnEditGroup;
    @FXML private Button btnDeleteGroup;
    @FXML private TableView<AccountGroup> tblGroups;
    @FXML private TableColumn<AccountGroup, String> colGrpName;
    @FXML private TableColumn<AccountGroup, String> colGrpParent;
    @FXML private TableColumn<AccountGroup, String> colGrpNature;
    @FXML private TableColumn<AccountGroup, String> colGrpOrigin;
    @FXML private Label lblGroupFormTitle;
    @FXML private Label lblInheritedNature;
    @FXML private TextField txtSubGroupName;
    @FXML private ComboBox<AccountGroup> cmbParentGroup;
    @FXML private Button btnCancelGroupEdit;

    @FXML private VBox treePane;
    @FXML private TreeTableView<CoaTreeNode> treeCoa;
    @FXML private TreeTableColumn<CoaTreeNode, String> colTreeName;
    @FXML private TreeTableColumn<CoaTreeNode, String> colTreeKind;
    @FXML private TreeTableColumn<CoaTreeNode, String> colTreeOpening;
    @FXML private TreeTableColumn<CoaTreeNode, String> colTreeCurrent;

    @FXML private Label lblTotalOpeningDr;
    @FXML private Label lblTotalOpeningCr;
    @FXML private Label lblOpeningDiff;
    @FXML private Label lblStatus;

    @FXML private Label lblFormBadge;
    @FXML private Label lblFormTitle;
    @FXML private Label lblSystemLedgerBadge;
    @FXML private VBox formFieldsContainer;
    @FXML private TextField txtLedgerName;
    @FXML private TextField txtAlias;
    @FXML private ComboBox<AccountGroup> cmbGroup;
    @FXML private TextField txtOpeningBalance;
    @FXML private ComboBox<DrCr> cmbDrCr;
    @FXML private Label lblPnlWarning;
    @FXML private Label lblCurrentBalancePreview;

    @FXML private VBox secPartyDetails;
    @FXML private ComboBox<GstRegistrationType> cmbGstRegType;
    @FXML private TextField txtGstin;
    @FXML private Label lblGstinHint;
    @FXML private TextField txtPan;
    @FXML private TextField txtStateName;
    @FXML private TextField txtStateCode;
    @FXML private TextField txtAddress;
    @FXML private TextField txtPhone;
    @FXML private TextField txtEmail;
    @FXML private CheckBox chkBillByBill;
    @FXML private TextField txtCreditDays;
    @FXML private TextField txtCreditLimit;

    @FXML private VBox secBankDetails;
    @FXML private TextField txtAccountHolder;
    @FXML private TextField txtBankAccountNo;
    @FXML private TextField txtIfscCode;
    @FXML private TextField txtBankName;
    @FXML private TextField txtBankBranch;

    @FXML private VBox secTaxDetails;
    @FXML private ComboBox<String> cmbTaxType;
    @FXML private ComboBox<String> cmbTaxHead;
    @FXML private TextField txtTaxRate;

    @FXML private VBox secRevenueExpenseDetails;
    @FXML private CheckBox chkGstApplicable;
    @FXML private TextField txtHsnSac;
    @FXML private TextField txtGstRate;
    @FXML private CheckBox chkCostCentres;

    @FXML private VBox secTdsDetails;
    @FXML private CheckBox chkTdsDeductible;
    @FXML private ComboBox<String> cmbTdsDeducteeType;
    @FXML private ComboBox<TdsSection> cmbDefaultTdsSection;

    @FXML private VBox costCentresPane;
    @FXML private TableView<CostCentre> tblCostCentres;
    @FXML private TableColumn<CostCentre, String> colCcName;
    @FXML private TableColumn<CostCentre, String> colCcParent;
    @FXML private TableColumn<CostCentre, String> colCcCategory;
    @FXML private Label lblCcFormTitle;
    @FXML private TextField txtCcName;
    @FXML private ComboBox<CostCentre> cmbCcParent;
    @FXML private TextField txtCcCategory;
    @FXML private Button btnDeleteCc;

    @FXML private Button btnCancelEdit;
    @FXML private Button btnSaveLedger;

    private ApplicationContext context;
    private Ledger editingLedger;
    private AccountGroup editingGroup;
    private CostCentre editingCostCentre;
    private List<CostCentre> cachedCostCentres = List.of();
    private final Map<Long, AccountGroup> groupsById = new HashMap<>();
    private List<AccountGroup> cachedGroups = List.of();
    private List<Ledger> cachedLedgers = List.of();
    private boolean suppressFormListeners = false;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        configureViewToggle();
        configureLedgersTable();
        configureGroupsTable();
        configureTreeTable();
        configureRightForm();
        configureCostCentresTab();
        configureTdsSection();
        onRefresh();
        reloadCostCentresAndTds();
        applyFeatureVisibility();
        TableTooltipSupport.enableCellTooltips(tblLedgers);
        TableTooltipSupport.enableCellTooltips(tblGroups);
        TableTooltipSupport.enableCellTooltips(tblCostCentres);
        TableTooltipSupport.enableTreeCellTooltips(treeCoa);
        TooltipHelper.installOnTextField(txtSearchLedger, "Filter ledgers by Name, Alias, or GSTIN");
        TooltipHelper.bindDynamicValue(cmbFilterGroup, "Filter Ledgers by Account Group");
        TooltipHelper.bindDynamicValue(cmbGroup, "Select Account Group (determines Dr/Cr nature & conditional fields)");
        TooltipHelper.bindDynamicText(lblTotalOpeningDr);
        TooltipHelper.bindDynamicText(lblTotalOpeningCr);
        TooltipHelper.bindDynamicText(lblOpeningDiff);
        TooltipHelper.bindDynamicText(lblFormBadge);
    }

    private void configureViewToggle() {
        coaModeToggleGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null && oldT != null) {
                oldT.setSelected(true);
                return;
            }
            boolean showLedgers = newT == tglLedgersView;
            boolean showGroups = newT == tglGroupsView;
            boolean showTree = newT == tglTreeView;
            boolean showCc = newT == tglCostCentresView;
            setVisibleManaged(ledgersPane, showLedgers);
            setVisibleManaged(groupsPane, showGroups);
            setVisibleManaged(treePane, showTree);
            setVisibleManaged(costCentresPane, showCc);
        });
    }

    private void configureCostCentresTab() {
        tblCostCentres.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        colCcName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colCcParent.setCellValueFactory(c -> {
            Long pid = c.getValue().parentId();
            if (pid == null) return new SimpleStringProperty("(Primary)");
            return new SimpleStringProperty(cachedCostCentres.stream()
                    .filter(cc -> cc.id() == pid).map(CostCentre::name).findFirst().orElse(""));
        });
        colCcCategory.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        cmbCcParent.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(CostCentre c) { return c == null ? "(Primary)" : c.name(); }
            @Override public CostCentre fromString(String s) { return null; }
        });
        tblCostCentres.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n == null) {
                btnDeleteCc.setDisable(true);
                return;
            }
            editingCostCentre = n;
            lblCcFormTitle.setText("Edit Cost Centre: " + n.name());
            txtCcName.setText(n.name());
            txtCcCategory.setText(n.category());
            cmbCcParent.setValue(n.parentId() == null ? null : cachedCostCentres.stream()
                    .filter(cc -> cc.id() == n.parentId()).findFirst().orElse(null));
            btnDeleteCc.setDisable(false);
        });
    }

    private void configureTdsSection() {
        cmbTdsDeducteeType.setItems(FXCollections.observableArrayList("Company", "Individual/HUF"));
        cmbTdsDeducteeType.setValue("Company");
        cmbDefaultTdsSection.setConverter(new javafx.util.StringConverter<>() {
            @Override public String toString(TdsSection s) { return s == null ? "None" : s.displayLabel(); }
            @Override public TdsSection fromString(String str) { return null; }
        });
        TooltipHelper.bindDynamicValue(cmbDefaultTdsSection, "Default TDS Nature of Payment Section");
    }

    private void reloadCostCentresAndTds() {
        context.createCostCentreService().ifPresent(ccService -> {
            cachedCostCentres = ccService.listActiveCostCentres();
            tblCostCentres.setItems(FXCollections.observableArrayList(cachedCostCentres));
            cmbCcParent.setItems(FXCollections.observableArrayList(cachedCostCentres));
        });
        context.createTdsRepository().ifPresent(tdsRepo -> {
            var sections = tdsRepo.listActiveSections();
            cmbDefaultTdsSection.setItems(FXCollections.observableArrayList(sections));
        });
    }

    @FXML
    private void onNewCostCentre() {
        editingCostCentre = null;
        lblCcFormTitle.setText("Create Cost Centre");
        txtCcName.clear();
        cmbCcParent.setValue(null);
        txtCcCategory.setText("Primary Cost Category");
        btnDeleteCc.setDisable(true);
    }

    @FXML
    private void onSaveCostCentre() {
        context.createCostCentreService().ifPresent(ccService -> {
            try {
                CostCentre parent = cmbCcParent.getValue();
                if (editingCostCentre == null) {
                    ccService.createCostCentre(txtCcName.getText(),
                            parent != null ? parent.id() : null, txtCcCategory.getText());
                    setStatus("Created Cost Centre '" + txtCcName.getText().trim() + "'.", false);
                } else {
                    ccService.updateCostCentre(editingCostCentre.id(), txtCcName.getText(),
                            parent != null ? parent.id() : null, txtCcCategory.getText());
                    setStatus("Updated Cost Centre.", false);
                }
                reloadCostCentresAndTds();
                onNewCostCentre();
            } catch (Exception ex) {
                setStatus(ex.getMessage(), true);
            }
        });
    }

    @FXML
    private void onDeleteCostCentre() {
        if (editingCostCentre == null) return;
        context.createCostCentreService().ifPresent(ccService -> {
            try {
                ccService.deleteCostCentre(editingCostCentre.id());
                reloadCostCentresAndTds();
                onNewCostCentre();
                setStatus("Deleted Cost Centre.", false);
            } catch (Exception ex) {
                setStatus(ex.getMessage(), true);
            }
        });
    }

    private void configureLedgersTable() {
        tblLedgers.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        colLedgerName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGroup.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));
        colOpeningBalance.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().openingBalance(), c.getValue().openingBalanceType())));
        colOpeningBalance.getStyleClass().add("money-cell");

        colCurrentBalance.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().currentBalance(), c.getValue().currentBalanceType())));
        colCurrentBalance.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("debit-text", "credit-text");
                if (!getStyleClass().contains("money-cell")) {
                    getStyleClass().add("money-cell");
                }
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(item);
                Ledger rowLedger = getTableRow() != null ? getTableRow().getItem() : null;
                if (rowLedger != null && !MoneyUtils.isZero(rowLedger.currentBalance())) {
                    getStyleClass().add(rowLedger.currentBalanceType() == DrCr.DR ? "debit-text" : "credit-text");
                }
            }
        });
        colGstin.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().gstin() == null ? "" : c.getValue().gstin().trim()));

        tblLedgers.getSelectionModel().selectedItemProperty().addListener((obs, o, selected) ->
                updateLedgerActionButtons(selected));

        tblLedgers.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tblLedgers.getSelectionModel().getSelectedItem() != null) {
                onViewStatement();
            }
        });
        tblLedgers.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && tblLedgers.getSelectionModel().getSelectedItem() != null) {
                onViewStatement();
                event.consume();
            }
        });

        cmbFilterGroup.setOnAction(e -> applyLedgerFilters());
        txtSearchLedger.textProperty().addListener((obs, o, n) -> applyLedgerFilters());
    }

    private void configureGroupsTable() {
        tblGroups.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        colGrpName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGrpParent.setCellValueFactory(c -> {
            Long pid = c.getValue().parentId();
            if (pid == null) {
                return new SimpleStringProperty("— (Primary)");
            }
            AccountGroup parent = groupsById.get(pid);
            return new SimpleStringProperty(parent != null ? parent.name() : "");
        });
        colGrpNature.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().nature().getDisplayName()));
        colGrpOrigin.setCellValueFactory(c -> {
            AccountGroup g = c.getValue();
            if (!g.systemDefault()) {
                return new SimpleStringProperty("Custom");
            }
            return new SimpleStringProperty(g.primary() ? "System Primary" : "System Sub-Group");
        });

        tblGroups.getSelectionModel().selectedItemProperty().addListener((obs, o, selected) -> {
            boolean editable = selected != null && !selected.systemDefault();
            btnEditGroup.setDisable(!editable);
            btnDeleteGroup.setDisable(!editable);
        });

        txtSearchGroup.textProperty().addListener((obs, o, n) -> applyGroupFilter(n));

        SearchableComboBoxSupport.install(cmbParentGroup, g -> g.name() + " [" + g.nature().getDisplayName() + "]");
        cmbParentGroup.getSelectionModel().selectedItemProperty().addListener((obs, o, parent) -> {
            if (parent != null) {
                lblInheritedNature.setText("Inherited Nature: " + parent.nature().getDisplayName());
            }
        });
    }

    private void configureTreeTable() {
        treeCoa.setColumnResizePolicy(TreeTableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        colTreeName.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getValue().name()));
        colTreeKind.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getValue().kind()));
        colTreeOpening.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getValue().formattedOpening()));
        colTreeOpening.getStyleClass().add("money-cell");

        colTreeCurrent.setCellValueFactory(p -> new SimpleStringProperty(p.getValue().getValue().formattedCurrent()));
        colTreeCurrent.setCellFactory(col -> new TreeTableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("debit-text", "credit-text");
                if (!getStyleClass().contains("money-cell")) {
                    getStyleClass().add("money-cell");
                }
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(item);
                TreeItem<CoaTreeNode> treeItem = getTreeTableRow() != null ? getTreeTableRow().getTreeItem() : null;
                if (treeItem != null && !MoneyUtils.isZero(treeItem.getValue().currentAmount())) {
                    getStyleClass().add(treeItem.getValue().currentSide() == DrCr.DR ? "debit-text" : "credit-text");
                }
            }
        });

        treeCoa.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                TreeItem<CoaTreeNode> selected = treeCoa.getSelectionModel().getSelectedItem();
                if (selected != null && selected.getValue().isLedger()) {
                    openStatementForLedger(selected.getValue().ledger());
                }
            }
        });
        treeCoa.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                TreeItem<CoaTreeNode> selected = treeCoa.getSelectionModel().getSelectedItem();
                if (selected != null && selected.getValue().isLedger()) {
                    openStatementForLedger(selected.getValue().ledger());
                    event.consume();
                }
            }
        });
    }

    private void configureRightForm() {
        formFieldsContainer.getProperties().put(CUSTOM_ENTER_KEY, Boolean.TRUE);
        formFieldsContainer.addEventFilter(KeyEvent.KEY_PRESSED, this::handleFormEnterTraversal);

        cmbDrCr.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.getSelectionModel().select(DrCr.DR);

        SearchableComboBoxSupport.install(cmbGroup, g -> g.name() + " [" + g.nature().getDisplayName() + "]");
        cmbGroup.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                if (!suppressFormListeners && editingLedger == null) {
                    cmbDrCr.getSelectionModel().select(newVal.nature().getNormalBalance());
                    chkBillByBill.setSelected(Ledger.isDefaultBillWiseGroup(newVal.name()));
                }
                adaptSectionsForGroup(newVal);
                updatePnlOpeningWarning();
            }
        });

        txtOpeningBalance.textProperty().addListener((obs, o, n) -> updatePnlOpeningWarning());

        cmbGstRegType.setItems(FXCollections.observableArrayList(GstRegistrationType.values()));
        cmbGstRegType.setValue(GstRegistrationType.REGULAR);

        cmbTaxType.setItems(FXCollections.observableArrayList("GST", "TDS", "Other"));
        cmbTaxType.setValue("GST");
        cmbTaxHead.setItems(FXCollections.observableArrayList("CGST", "SGST", "IGST", "Cess", "Other"));
        cmbTaxHead.setValue("CGST");

        txtGstin.textProperty().addListener((obs, oldVal, newVal) -> handleGstinTyping(newVal));
        updateModeHeader();
    }

    private void handleFormEnterTraversal(KeyEvent event) {
        if (event.getCode() != KeyCode.ENTER || event.isControlDown() || event.isAltDown()) {
            return;
        }
        Node focusOwner = formFieldsContainer.getScene() != null ? formFieldsContainer.getScene().getFocusOwner() : null;
        if (focusOwner == null) {
            return;
        }
        List<Node> ordered = getOrderedVisibleFormFields();
        int idx = indexOfFocusedControl(ordered, focusOwner);
        if (idx >= 0) {
            if (idx + 1 < ordered.size()) {
                ordered.get(idx + 1).requestFocus();
            } else {
                btnSaveLedger.requestFocus();
            }
            event.consume();
        }
    }

    private List<Node> getOrderedVisibleFormFields() {
        List<Node> candidates = List.of(
                txtLedgerName, txtAlias, cmbGroup, txtOpeningBalance, cmbDrCr,
                cmbGstRegType, txtGstin, txtPan, txtStateName, txtStateCode,
                txtAddress, txtPhone, txtEmail, chkBillByBill, txtCreditDays, txtCreditLimit,
                txtAccountHolder, txtBankAccountNo, txtIfscCode, txtBankName, txtBankBranch,
                cmbTaxType, cmbTaxHead, txtTaxRate,
                chkGstApplicable, txtHsnSac, txtGstRate, chkCostCentres
        );
        List<Node> visible = new ArrayList<>();
        for (Node n : candidates) {
            if (isNodeEffectivelyVisible(n)) {
                visible.add(n);
            }
        }
        return visible;
    }

    private static boolean isNodeEffectivelyVisible(Node node) {
        Node current = node;
        while (current != null) {
            if (!current.isVisible() || !current.isManaged() || current.isDisabled()) {
                return false;
            }
            current = current.getParent();
        }
        return true;
    }

    private static int indexOfFocusedControl(List<Node> ordered, Node focusOwner) {
        for (int i = 0; i < ordered.size(); i++) {
            Node candidate = ordered.get(i);
            Node cursor = focusOwner;
            while (cursor != null) {
                if (cursor == candidate) {
                    return i;
                }
                cursor = cursor.getParent();
            }
        }
        return -1;
    }

    private void handleGstinTyping(String raw) {
        if (raw == null || raw.isBlank()) {
            lblGstinHint.setVisible(false);
            lblGstinHint.setManaged(false);
            return;
        }
        GstinDetails details = GstinValidator.inspect(raw);
        lblGstinHint.setVisible(true);
        lblGstinHint.setManaged(true);
        lblGstinHint.getStyleClass().removeAll("credit-text", "warning-text", "negative-text");

        if (!details.formatValid()) {
            lblGstinHint.getStyleClass().add("warning-text");
            lblGstinHint.setText("Format: 15-char GSTIN (2-digit state + 10-char PAN + 1 + Z + check)");
            return;
        }
        if (!suppressFormListeners) {
            txtStateCode.setText(details.stateCode());
            if (!details.stateName().isBlank()) {
                txtStateName.setText(details.stateName());
            }
            txtPan.setText(details.pan());
        }
        if (details.checksumValid()) {
            lblGstinHint.getStyleClass().add("credit-text");
            String st = details.stateName().isBlank() ? details.stateCode() : details.stateCode() + " - " + details.stateName();
            lblGstinHint.setText("Verified GSTIN checksum • State: " + st);
        } else {
            lblGstinHint.getStyleClass().add("warning-text");
            String expected = details.expectedCheckDigit().map(String::valueOf).orElse("?");
            lblGstinHint.setText("Format valid (checksum expects '" + expected + "') • State & PAN populated");
        }
    }

    private void adaptSectionsForGroup(AccountGroup group) {
        CompanyFeatures f = activeFeatures();
        LedgerFormCategory category = OpeningBalanceReconciler.resolveFormCategory(group, groupsById);
        setVisibleManaged(secPartyDetails, category == LedgerFormCategory.PARTY);
        setVisibleManaged(secBankDetails, category == LedgerFormCategory.BANK);
        setVisibleManaged(secTaxDetails, category == LedgerFormCategory.TAX);
        setVisibleManaged(secRevenueExpenseDetails, category == LedgerFormCategory.REVENUE_EXPENSE);
        boolean showTds = f.enableTds() && (category == LedgerFormCategory.PARTY || category == LedgerFormCategory.REVENUE_EXPENSE);
        setVisibleManaged(secTdsDetails, showTds);
        txtGstin.setDisable(!f.enableGst());
        cmbGstRegType.setDisable(!f.enableGst());
        chkGstApplicable.setDisable(!f.enableGst());
        chkBillByBill.setDisable(!f.enableBillByBill());
        chkCostCentres.setDisable(!f.enableCostCentres());
    }

    private CompanyFeatures activeFeatures() {
        return context != null
                ? context.getActiveSession().map(s -> CompanyFeatures.fromProfile(s.getProfile())).orElse(CompanyFeatures.defaults())
                : CompanyFeatures.defaults();
    }

    private void applyFeatureVisibility() {
        CompanyFeatures f = activeFeatures();
        setVisibleManaged(tglCostCentresView, f.enableCostCentres());
        if (!f.enableCostCentres() && tglCostCentresView.isSelected()) {
            tglLedgersView.setSelected(true);
        }
        AccountGroup currentGroup = cmbGroup.getValue();
        if (currentGroup != null) {
            adaptSectionsForGroup(currentGroup);
        }
    }

    private void updatePnlOpeningWarning() {
        AccountGroup group = SearchableComboBoxSupport.requireValidSelection(cmbGroup)
                .orElse(cmbGroup.getValue());
        boolean isPnl = OpeningBalanceReconciler.isNominalPnlGroup(group);
        BigDecimal entered = MoneyUtils.ZERO;
        try {
            if (txtOpeningBalance.getText() != null && !txtOpeningBalance.getText().isBlank()) {
                entered = MoneyUtils.of(txtOpeningBalance.getText());
            }
        } catch (RuntimeException ignored) {
            // Ignored while typing partial numbers
        }
        boolean show = isPnl && !MoneyUtils.isZero(entered);
        setVisibleManaged(lblPnlWarning, show);
    }

    @Override
    public void onShow() {
        onRefresh();
        reloadCostCentresAndTds();
        applyFeatureVisibility();
        activateScreenShortcuts();
    }

    public void activateScreenShortcuts() {
        if (context == null) {
            return;
        }
        ShortcutRegistry registry = context.getShortcutRegistry();
        registry.clearScreenBindings();
        registry.registerScreen(ShortcutKey.ctrl(KeyCode.A), "Save Ledger", this::onSaveLedger);
        registry.registerScreen(ShortcutKey.alt(KeyCode.C), "Create Ledger", this::focusCreateLedgerField);
    }

    private void focusCreateLedgerField() {
        tglLedgersView.setSelected(true);
        if (editingLedger != null) {
            onCancelEdit();
        }
        Platform.runLater(() -> txtLedgerName.requestFocus());
    }

    @Override
    public boolean handleEscapeAction() {
        if (editingLedger != null) {
            onCancelEdit();
            return true;
        }
        if (editingGroup != null) {
            onCancelGroupEdit();
            return true;
        }
        return false;
    }

    @Override
    public boolean hasUnsavedChanges() {
        if (editingLedger != null || editingGroup != null) {
            return true;
        }
        boolean hasOb = false;
        try {
            if (txtOpeningBalance.getText() != null && !txtOpeningBalance.getText().isBlank()) {
                hasOb = !MoneyUtils.isZero(MoneyUtils.of(txtOpeningBalance.getText()));
            }
        } catch (RuntimeException ignored) {
            hasOb = true;
        }
        return isNonBlank(txtLedgerName)
                || isNonBlank(txtAlias)
                || isNonBlank(txtGstin)
                || isNonBlank(txtBankAccountNo)
                || isNonBlank(txtAddress)
                || hasOb
                || isNonBlank(txtSubGroupName);
    }

    @FXML
    private void onRefresh() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            setStatus("Open or create a company first (F1 or Alt+F3).", false);
            tblLedgers.setItems(FXCollections.emptyObservableList());
            tblGroups.setItems(FXCollections.emptyObservableList());
            treeCoa.setRoot(null);
            updateOpeningSummaryBar(List.of());
            return;
        }

        AccountMasterService service = serviceOpt.get();
        this.cachedGroups = service.listAllGroups();
        this.groupsById.clear();
        for (AccountGroup g : cachedGroups) {
            groupsById.put(g.id(), g);
        }
        this.cachedLedgers = service.listActiveLedgers();

        AccountGroup selectedFormGroup = SearchableComboBoxSupport.requireValidSelection(cmbGroup).orElse(null);
        SearchableComboBoxSupport.setItems(cmbGroup, cachedGroups);
        if (selectedFormGroup != null) {
            cachedGroups.stream().filter(g -> g.id() == selectedFormGroup.id()).findFirst()
                    .ifPresent(g -> cmbGroup.setValue(g));
        } else if (!cachedGroups.isEmpty() && cmbGroup.getSelectionModel().isEmpty()) {
            cmbGroup.getSelectionModel().selectFirst();
        }

        SearchableComboBoxSupport.setItems(cmbParentGroup, cachedGroups);
        if (!cachedGroups.isEmpty() && cmbParentGroup.getSelectionModel().isEmpty()) {
            cmbParentGroup.getSelectionModel().selectFirst();
        }

        GroupFilterOption currentFilter = cmbFilterGroup.getValue();
        List<GroupFilterOption> filterOptions = new ArrayList<>();
        filterOptions.add(new GroupFilterOption(null, "All Groups (" + cachedGroups.size() + ")"));
        for (AccountGroup g : cachedGroups) {
            filterOptions.add(new GroupFilterOption(g.id(), g.name()));
        }
        cmbFilterGroup.setItems(FXCollections.observableArrayList(filterOptions));
        if (currentFilter != null) {
            filterOptions.stream()
                    .filter(o -> java.util.Objects.equals(o.groupId(), currentFilter.groupId()))
                    .findFirst()
                    .ifPresentOrElse(o -> cmbFilterGroup.setValue(o), () -> cmbFilterGroup.getSelectionModel().selectFirst());
        } else {
            cmbFilterGroup.getSelectionModel().selectFirst();
        }

        applyLedgerFilters();
        applyGroupFilter(txtSearchGroup.getText());
        rebuildHierarchyTree();
        updateOpeningSummaryBar(cachedLedgers);
        setStatus("Loaded " + cachedLedgers.size() + " ledgers across " + cachedGroups.size() + " groups.", false);
    }

    private void applyLedgerFilters() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            return;
        }
        Long groupId = cmbFilterGroup.getValue() != null ? cmbFilterGroup.getValue().groupId() : null;
        List<Ledger> filtered = serviceOpt.get().filterLedgers(txtSearchLedger.getText(), groupId);
        tblLedgers.setItems(FXCollections.observableArrayList(filtered));
        updateLedgerActionButtons(tblLedgers.getSelectionModel().getSelectedItem());
    }

    private void applyGroupFilter(String query) {
        String q = query == null ? "" : query.trim().toLowerCase();
        List<AccountGroup> filtered = q.isEmpty()
                ? cachedGroups
                : cachedGroups.stream()
                .filter(g -> g.name().toLowerCase().contains(q)
                        || g.nature().getDisplayName().toLowerCase().contains(q))
                .toList();
        tblGroups.setItems(FXCollections.observableArrayList(filtered));
    }

    private void rebuildHierarchyTree() {
        Map<Long, List<AccountGroup>> childGroupsMap = new HashMap<>();
        for (AccountGroup g : cachedGroups) {
            childGroupsMap.computeIfAbsent(g.parentId(), k -> new ArrayList<>()).add(g);
        }
        Map<Long, List<Ledger>> ledgersByGroup = new HashMap<>();
        for (Ledger l : cachedLedgers) {
            ledgersByGroup.computeIfAbsent(l.groupId(), k -> new ArrayList<>()).add(l);
        }

        TreeItem<CoaTreeNode> root = new TreeItem<>(new CoaTreeNode(
                "Root", "Root", MoneyUtils.ZERO, DrCr.DR, MoneyUtils.ZERO, DrCr.DR, false, null));
        for (AccountGroup top : childGroupsMap.getOrDefault(null, List.of())) {
            root.getChildren().add(buildGroupTreeItem(top, childGroupsMap, ledgersByGroup));
        }
        treeCoa.setRoot(root);
    }

    private TreeItem<CoaTreeNode> buildGroupTreeItem(
            AccountGroup group,
            Map<Long, List<AccountGroup>> childGroupsMap,
            Map<Long, List<Ledger>> ledgersByGroup
    ) {
        List<TreeItem<CoaTreeNode>> children = new ArrayList<>();
        BigDecimal signedOpeningNet = MoneyUtils.ZERO;
        BigDecimal signedCurrentNet = MoneyUtils.ZERO;

        for (AccountGroup childGroup : childGroupsMap.getOrDefault(group.id(), List.of())) {
            TreeItem<CoaTreeNode> subItem = buildGroupTreeItem(childGroup, childGroupsMap, ledgersByGroup);
            CoaTreeNode subVal = subItem.getValue();
            signedOpeningNet = MoneyUtils.add(signedOpeningNet, toSigned(subVal.openingAmount(), subVal.openingSide()));
            signedCurrentNet = MoneyUtils.add(signedCurrentNet, toSigned(subVal.currentAmount(), subVal.currentSide()));
            children.add(subItem);
        }

        for (Ledger ledger : ledgersByGroup.getOrDefault(group.id(), List.of())) {
            signedOpeningNet = MoneyUtils.add(signedOpeningNet, toSigned(ledger.openingBalance(), ledger.openingBalanceType()));
            signedCurrentNet = MoneyUtils.add(signedCurrentNet, toSigned(ledger.currentBalance(), ledger.currentBalanceType()));
            TreeItem<CoaTreeNode> leaf = new TreeItem<>(new CoaTreeNode(
                    ledger.name(),
                    ledger.systemDefault() ? "System Ledger" : "Ledger",
                    ledger.openingBalance(),
                    ledger.openingBalanceType(),
                    ledger.currentBalance(),
                    ledger.currentBalanceType(),
                    true,
                    ledger
            ));
            children.add(leaf);
        }

        DrCr grpObSide = signedOpeningNet.signum() > 0 ? DrCr.DR
                : (signedOpeningNet.signum() < 0 ? DrCr.CR : group.nature().getNormalBalance());
        DrCr grpCurSide = signedCurrentNet.signum() > 0 ? DrCr.DR
                : (signedCurrentNet.signum() < 0 ? DrCr.CR : group.nature().getNormalBalance());

        TreeItem<CoaTreeNode> groupItem = new TreeItem<>(new CoaTreeNode(
                group.name(),
                group.nature().getDisplayName() + (group.primary() ? " (Primary)" : ""),
                signedOpeningNet.abs(),
                grpObSide,
                signedCurrentNet.abs(),
                grpCurSide,
                false,
                null
        ));
        groupItem.getChildren().setAll(children);
        groupItem.setExpanded(group.primary());
        return groupItem;
    }

    private static BigDecimal toSigned(BigDecimal amt, DrCr side) {
        BigDecimal scaled = MoneyUtils.scaleInternal(amt);
        return side == DrCr.CR ? scaled.negate() : scaled;
    }

    private void updateOpeningSummaryBar(List<Ledger> ledgers) {
        OpeningBalanceSummary summary = OpeningBalanceReconciler.reconcileLedgers(ledgers);
        lblTotalOpeningDr.setText("Total Opening Dr: ₹ " + IndianCurrencyFormatter.format(summary.totalOpeningDr()));
        lblTotalOpeningCr.setText("Total Opening Cr: ₹ " + IndianCurrencyFormatter.format(summary.totalOpeningCr()));

        lblOpeningDiff.getStyleClass().removeAll("credit-text", "negative-text", "warning-text");
        if (summary.isBalanced()) {
            lblOpeningDiff.getStyleClass().add("credit-text");
            lblOpeningDiff.setText("Diff in Opening Balances: ₹ 0.00 (Matched)");
        } else {
            lblOpeningDiff.getStyleClass().add("negative-text");
            lblOpeningDiff.setText("Diff in Opening Balances: ₹ "
                    + IndianCurrencyFormatter.format(summary.netDifference())
                    + " (Excess " + summary.excessSide().name() + ")");
        }
    }

    private void updateLedgerActionButtons(Ledger selected) {
        btnViewStatement.setDisable(selected == null);
        btnEditLedger.setDisable(selected == null);
        btnDeleteLedger.setDisable(selected == null || selected.systemDefault());
    }

    @FXML
    private void onNewLedgerClick() {
        onCancelEdit();
        txtLedgerName.requestFocus();
    }

    @FXML
    private void onViewStatement() {
        Ledger target = tblLedgers.getSelectionModel().getSelectedItem();
        if (target == null && tglTreeView.isSelected() && treeCoa.getSelectionModel().getSelectedItem() != null) {
            CoaTreeNode node = treeCoa.getSelectionModel().getSelectedItem().getValue();
            if (node.isLedger()) {
                target = node.ledger();
            }
        }
        if (target == null) {
            setStatus("Select a ledger to view its statement.", true);
            return;
        }
        openStatementForLedger(target);
    }

    private void openStatementForLedger(Ledger ledger) {
        if (ledger == null || context == null) {
            return;
        }
        FinancialYear fy = context.getActiveSession()
                .map(s -> FinancialYear.forDate(s.getProfile().financialYearStart()))
                .orElseGet(FinancialYear::current);
        context.getEventBus().publish(new OpenReportDrillDownEvent(
                ReportType.LEDGER_STATEMENT,
                ledger.id(),
                fy.getStartDate(),
                fy.getEndDate()
        ));
    }

    @FXML
    private void onEditTreeSelectedLedger() {
        TreeItem<CoaTreeNode> item = treeCoa.getSelectionModel().getSelectedItem();
        if (item == null || !item.getValue().isLedger()) {
            setStatus("Select a ledger row inside the Hierarchy Tree to edit.", true);
            return;
        }
        populateFormForEdit(item.getValue().ledger());
    }

    @FXML
    private void onEditSelected() {
        Ledger selected = tblLedgers.getSelectionModel().getSelectedItem();
        if (selected == null) {
            setStatus("Select a ledger to edit.", true);
            return;
        }
        populateFormForEdit(selected);
    }

    private void populateFormForEdit(Ledger selected) {
        suppressFormListeners = true;
        try {
            this.editingLedger = selected;
            updateModeHeader();

            txtLedgerName.setText(selected.name());
            txtAlias.setText(nullToEmpty(selected.alias()));
            AccountGroup group = groupsById.get(selected.groupId());
            if (group != null) {
                cmbGroup.setValue(group);
                adaptSectionsForGroup(group);
            }
            txtOpeningBalance.setText(MoneyUtils.scaleDisplay(selected.openingBalance()).toPlainString());
            cmbDrCr.setValue(selected.openingBalanceType());

            // Lock name and group for Profit & Loss A/c while keeping Opening Balance editable
            boolean lockIdentity = selected.systemDefault() && "Profit & Loss A/c".equalsIgnoreCase(selected.name());
            txtLedgerName.setDisable(lockIdentity);
            cmbGroup.setDisable(lockIdentity);
            txtOpeningBalance.setDisable(false);
            cmbDrCr.setDisable(false);

            setVisibleManaged(lblSystemLedgerBadge, selected.systemDefault());
            setVisibleManaged(lblCurrentBalancePreview, true);
            lblCurrentBalancePreview.setText("Current Balance: ₹ "
                    + IndianCurrencyFormatter.formatWithDrCr(selected.currentBalance(), selected.currentBalanceType())
                    + " (recalculates from Opening + Posted Vouchers on save)");

            // Party fields
            cmbGstRegType.setValue(selected.registrationType() != null ? selected.registrationType() : GstRegistrationType.REGULAR);
            txtGstin.setText(nullToEmpty(selected.gstin()));
            txtPan.setText(nullToEmpty(selected.pan()));
            txtStateCode.setText(nullToEmpty(selected.stateCode()));
            txtStateName.setText(nullToEmpty(selected.stateName()));
            txtAddress.setText(nullToEmpty(selected.address()));
            txtPhone.setText(nullToEmpty(selected.phone()));
            txtEmail.setText(nullToEmpty(selected.email()));
            chkBillByBill.setSelected(selected.billWiseEnabled());
            txtCreditDays.setText(String.valueOf(selected.creditDays()));
            txtCreditLimit.setText(MoneyUtils.scaleDisplay(selected.creditLimit()).toPlainString());

            // Bank fields
            txtAccountHolder.setText(nullToEmpty(selected.bankAccountHolder()));
            txtBankAccountNo.setText(nullToEmpty(selected.bankAccountNo()));
            txtIfscCode.setText(nullToEmpty(selected.ifscCode()));
            txtBankName.setText(nullToEmpty(selected.bankName()));
            txtBankBranch.setText(nullToEmpty(selected.bankBranch()));

            // Tax fields
            cmbTaxType.setValue(selected.taxType() != null ? selected.taxType() : "GST");
            cmbTaxHead.setValue(selected.taxHead() != null ? selected.taxHead() : "CGST");
            txtTaxRate.setText(MoneyUtils.scaleDisplay(selected.taxRate()).toPlainString());

            // Revenue / Expense fields
            chkGstApplicable.setSelected(selected.gstApplicable());
            txtHsnSac.setText(nullToEmpty(selected.hsnSac()));
            txtGstRate.setText(MoneyUtils.scaleDisplay(selected.taxRate()).toPlainString());
            chkCostCentres.setSelected(selected.costCentresEnabled());

            chkTdsDeductible.setSelected(selected.tdsDeductible());
            cmbTdsDeducteeType.setValue(selected.tdsDeducteeType() != null ? selected.tdsDeducteeType() : "Company");
            if (selected.defaultTdsSectionId() != null) {
                cmbDefaultTdsSection.getItems().stream()
                        .filter(s -> s.id() == selected.defaultTdsSectionId())
                        .findFirst()
                        .ifPresent(cmbDefaultTdsSection::setValue);
            } else {
                cmbDefaultTdsSection.setValue(null);
            }

            updatePnlOpeningWarning();
            handleGstinTyping(selected.gstin());
        } finally {
            suppressFormListeners = false;
        }
    }

    @FXML
    private void onCancelEdit() {
        suppressFormListeners = true;
        try {
            this.editingLedger = null;
            updateModeHeader();

            txtLedgerName.setDisable(false);
            cmbGroup.setDisable(false);
            txtOpeningBalance.setDisable(false);
            cmbDrCr.setDisable(false);
            setVisibleManaged(lblSystemLedgerBadge, false);
            setVisibleManaged(lblCurrentBalancePreview, false);

            txtLedgerName.clear();
            txtAlias.clear();
            txtOpeningBalance.setText("0.00");
            AccountGroup currentGroup = cmbGroup.getValue();
            if (currentGroup != null) {
                cmbDrCr.setValue(currentGroup.nature().getNormalBalance());
                adaptSectionsForGroup(currentGroup);
                chkBillByBill.setSelected(Ledger.isDefaultBillWiseGroup(currentGroup.name()));
            } else {
                cmbDrCr.setValue(DrCr.DR);
                chkBillByBill.setSelected(false);
            }

            cmbGstRegType.setValue(GstRegistrationType.REGULAR);
            txtGstin.clear();
            setVisibleManaged(lblGstinHint, false);
            txtPan.clear();
            txtStateCode.setText("19");
            txtStateName.setText("West Bengal");
            txtAddress.clear();
            txtPhone.clear();
            txtEmail.clear();
            txtCreditDays.setText("0");
            txtCreditLimit.setText("0.00");

            txtAccountHolder.clear();
            txtBankAccountNo.clear();
            txtIfscCode.clear();
            txtBankName.clear();
            txtBankBranch.clear();

            cmbTaxType.setValue("GST");
            cmbTaxHead.setValue("CGST");
            txtTaxRate.setText("0.00");

            chkGstApplicable.setSelected(false);
            txtHsnSac.clear();
            txtGstRate.setText("0.00");
            chkCostCentres.setSelected(false);
            setVisibleManaged(lblPnlWarning, false);
        } finally {
            suppressFormListeners = false;
        }
    }

    private void updateModeHeader() {
        lblFormBadge.getStyleClass().removeAll("voucher-badge-receipt", "voucher-badge-payment");
        if (editingLedger != null) {
            lblFormBadge.setText("EDIT");
            lblFormBadge.getStyleClass().add("voucher-badge-payment");
            lblFormTitle.setText("Edit Ledger: " + editingLedger.name());
            btnSaveLedger.setText("Update Ledger (Ctrl+A)");
        } else {
            lblFormBadge.setText("CREATE");
            lblFormBadge.getStyleClass().add("voucher-badge-receipt");
            lblFormTitle.setText("Create New Ledger");
            btnSaveLedger.setText("Save Ledger (Ctrl+A)");
        }
    }

    @FXML
    private void onDeleteSelected() {
        Ledger selected = tblLedgers.getSelectionModel().getSelectedItem();
        if (selected == null) {
            setStatus("Select a ledger to delete.", true);
            return;
        }
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            return;
        }
        AccountMasterService service = serviceOpt.get();
        if (selected.systemDefault()) {
            setStatus("System default ledger '" + selected.name() + "' cannot be deleted.", true);
            return;
        }
        LedgerVoucherStats stats = service.getPostedVoucherStats(selected.id());
        if (stats.postedVoucherCount() > 0) {
            String msg = "Cannot delete ledger: used in " + stats.postedVoucherCount()
                    + (stats.postedVoucherCount() == 1 ? " voucher" : " vouchers");
            setStatus(msg, true);
            Alert alert = new Alert(Alert.AlertType.WARNING, msg, ButtonType.OK);
            alert.setTitle("Delete Blocked");
            alert.setHeaderText("Ledger Has Posted Vouchers");
            styleDialog(alert);
            alert.showAndWait();
            return;
        }

        Alert confirm = new Alert(
                Alert.AlertType.CONFIRMATION,
                "Delete ledger '" + selected.name() + "'?",
                ButtonType.YES, ButtonType.NO
        );
        confirm.setTitle("Confirm Delete");
        confirm.setHeaderText(null);
        styleDialog(confirm);
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }

        try {
            service.deleteLedger(selected.id());
            if (editingLedger != null && editingLedger.id() == selected.id()) {
                onCancelEdit();
            }
            onRefresh();
            setStatus("Deleted ledger: " + selected.name(), false);
        } catch (Exception ex) {
            setStatus("Error: " + ex.getMessage(), true);
        }
    }

    @FXML
    private void onSaveLedger() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            setStatus("Open or create a company first (F1 or Alt+F3).", true);
            return;
        }
        Optional<AccountGroup> groupOpt = SearchableComboBoxSupport.requireValidSelection(cmbGroup);
        if (groupOpt.isEmpty()) {
            setStatus("Select a valid Account Group from the list.", true);
            cmbGroup.requestFocus();
            return;
        }
        AccountGroup group = groupOpt.get();
        if (cmbDrCr.getValue() == null) {
            setStatus("Select Dr or Cr balance type.", true);
            cmbDrCr.requestFocus();
            return;
        }

        try {
            BigDecimal opening = MoneyUtils.of(txtOpeningBalance.getText());
            LedgerFormCategory cat = OpeningBalanceReconciler.resolveFormCategory(group, groupsById);
            BigDecimal effectiveTaxRate = MoneyUtils.ZERO;
            if (cat == LedgerFormCategory.TAX) {
                effectiveTaxRate = parseDecimalOrZero(txtTaxRate.getText());
            } else if (cat == LedgerFormCategory.REVENUE_EXPENSE) {
                effectiveTaxRate = parseDecimalOrZero(txtGstRate.getText());
            }

            LedgerSaveRequest request = new LedgerSaveRequest(
                    txtLedgerName.getText(),
                    txtAlias.getText(),
                    group.id(),
                    opening,
                    cmbDrCr.getValue(),
                    cmbGstRegType.getValue(),
                    txtGstin.getText(),
                    txtPan.getText(),
                    txtStateCode.getText(),
                    txtStateName.getText(),
                    txtAddress.getText(),
                    txtPhone.getText(),
                    txtEmail.getText(),
                    chkBillByBill.isSelected(),
                    parseIntOrZero(txtCreditDays.getText()),
                    parseDecimalOrZero(txtCreditLimit.getText()),
                    txtAccountHolder.getText(),
                    txtBankAccountNo.getText(),
                    txtIfscCode.getText(),
                    txtBankName.getText(),
                    txtBankBranch.getText(),
                    cmbTaxType.getValue(),
                    cmbTaxHead.getValue(),
                    effectiveTaxRate,
                    chkGstApplicable.isSelected(),
                    txtHsnSac.getText(),
                    chkCostCentres.isSelected(),
                    chkTdsDeductible.isSelected(),
                    cmbTdsDeducteeType.getValue(),
                    cmbDefaultTdsSection.getValue() != null ? cmbDefaultTdsSection.getValue().id() : null
            );

            AccountMasterService service = serviceOpt.get();
            if (editingLedger != null) {
                Ledger updated = service.updateLedger(editingLedger.id(), request);
                onCancelEdit();
                onRefresh();
                setStatus("Updated ledger '" + updated.name() + "' (Current: ₹ "
                        + IndianCurrencyFormatter.formatWithDrCr(updated.currentBalance(), updated.currentBalanceType()) + ").", false);
            } else {
                Ledger created = service.createLedger(request);
                onCancelEdit();
                onRefresh();
                setStatus("Created ledger: " + created.name(), false);
            }
        } catch (Exception ex) {
            setStatus("Error: " + ex.getMessage(), true);
        }
    }

    // --- Account Groups CRUD Handlers ---

    @FXML
    private void onNewGroupClick() {
        onCancelGroupEdit();
        txtSubGroupName.requestFocus();
    }

    @FXML
    private void onEditSelectedGroup() {
        AccountGroup selected = tblGroups.getSelectionModel().getSelectedItem();
        if (selected == null) {
            setStatus("Select a custom sub-group to edit.", true);
            return;
        }
        if (selected.systemDefault()) {
            setStatus("System-seeded Account Group '" + selected.name() + "' cannot be modified.", true);
            return;
        }
        this.editingGroup = selected;
        lblGroupFormTitle.setText("Edit Custom Sub-Group: " + selected.name());
        txtSubGroupName.setText(selected.name());
        if (selected.parentId() != null && groupsById.containsKey(selected.parentId())) {
            cmbParentGroup.setValue(groupsById.get(selected.parentId()));
        }
        setVisibleManaged(btnCancelGroupEdit, true);
        txtSubGroupName.requestFocus();
    }

    @FXML
    private void onCancelGroupEdit() {
        this.editingGroup = null;
        lblGroupFormTitle.setText("Create Custom Sub-Group");
        txtSubGroupName.clear();
        setVisibleManaged(btnCancelGroupEdit, false);
    }

    @FXML
    private void onSaveSubGroup() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            return;
        }
        Optional<AccountGroup> parentOpt = SearchableComboBoxSupport.requireValidSelection(cmbParentGroup);
        if (parentOpt.isEmpty()) {
            setStatus("Select a valid parent Account Group.", true);
            cmbParentGroup.requestFocus();
            return;
        }
        try {
            if (editingGroup != null) {
                AccountGroup updated = serviceOpt.get().updateSubGroup(
                        editingGroup.id(), txtSubGroupName.getText(), parentOpt.get().id());
                onCancelGroupEdit();
                onRefresh();
                setStatus("Updated sub-group: " + updated.name(), false);
            } else {
                AccountGroup created = serviceOpt.get().createSubGroup(
                        txtSubGroupName.getText(), parentOpt.get().id());
                onCancelGroupEdit();
                onRefresh();
                setStatus("Created sub-group '" + created.name() + "' (" + created.nature().getDisplayName() + ").", false);
            }
        } catch (Exception ex) {
            setStatus("Error: " + ex.getMessage(), true);
        }
    }

    @FXML
    private void onDeleteSelectedGroup() {
        AccountGroup selected = tblGroups.getSelectionModel().getSelectedItem();
        if (selected == null) {
            setStatus("Select a custom sub-group to delete.", true);
            return;
        }
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            return;
        }
        try {
            serviceOpt.get().deleteSubGroup(selected.id());
            if (editingGroup != null && editingGroup.id() == selected.id()) {
                onCancelGroupEdit();
            }
            onRefresh();
            setStatus("Deleted sub-group: " + selected.name(), false);
        } catch (Exception ex) {
            setStatus("Error: " + ex.getMessage(), true);
        }
    }

    @FXML
    private void onExpandAllTree() {
        setTreeExpanded(treeCoa.getRoot(), true);
    }

    @FXML
    private void onCollapseAllTree() {
        if (treeCoa.getRoot() == null) {
            return;
        }
        for (TreeItem<CoaTreeNode> child : treeCoa.getRoot().getChildren()) {
            setTreeExpanded(child, false);
        }
    }

    private void setTreeExpanded(TreeItem<CoaTreeNode> item, boolean expanded) {
        if (item == null) {
            return;
        }
        if (item != treeCoa.getRoot()) {
            item.setExpanded(expanded);
        }
        for (TreeItem<CoaTreeNode> child : item.getChildren()) {
            setTreeExpanded(child, expanded);
        }
    }

    private void setStatus(String message, boolean error) {
        lblStatus.getStyleClass().removeAll("secondary-text", "negative-text");
        lblStatus.getStyleClass().add(error ? "negative-text" : "secondary-text");
        lblStatus.setText(message == null ? "" : message);
    }

    private void styleDialog(Alert alert) {
        if (tblLedgers.getScene() != null) {
            if (tblLedgers.getScene().getWindow() != null) {
                alert.initOwner(tblLedgers.getScene().getWindow());
            }
            alert.getDialogPane().getStylesheets().addAll(tblLedgers.getScene().getStylesheets());
        }
    }

    private static void setVisibleManaged(Node node, boolean show) {
        node.setVisible(show);
        node.setManaged(show);
    }

    private static boolean isNonBlank(TextField tf) {
        return tf.getText() != null && !tf.getText().isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static BigDecimal parseDecimalOrZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return MoneyUtils.ZERO;
        }
        return MoneyUtils.of(raw);
    }

    private static int parseIntOrZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Credit days must be a whole number.");
        }
    }
}

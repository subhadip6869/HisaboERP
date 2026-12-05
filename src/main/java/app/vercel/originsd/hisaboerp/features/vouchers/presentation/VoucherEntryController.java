package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.QuickLedgerModal;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.GstSplit;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.ContraVoucherStrategy;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Context-aware controller for Voucher Entry (F4-F9, Ctrl+F8, Ctrl+F9, Alt+F7).
 * Adapts available ledgers, Dr/Cr defaults, GST Place-of-Supply, and Inventory/GST helper
 * to match the active voucher type.
 */
public class VoucherEntryController {

    @FXML private Label lblVoucherHeader;
    @FXML private Label lblVoucherBadge;
    @FXML private Label lblVoucherHint;
    @FXML private DatePicker dpVoucherDate;
    @FXML private TextField txtRefNo;
    @FXML private Label lblPosState;
    @FXML private TextField txtPosStateCode;

    @FXML private HBox inventoryGstBar;
    @FXML private ComboBox<StockItem> cmbStockItem;
    @FXML private TextField txtItemQty;
    @FXML private TextField txtItemRate;
    @FXML private Button btnAddStockItem;

    @FXML private ComboBox<DrCr> cmbDrCr;
    @FXML private ComboBox<Ledger> cmbLedger;
    @FXML private TextField txtAmount;
    @FXML private Button btnAddOrUpdateLine;

    @FXML private TableView<VoucherEntry> tblLines;
    @FXML private TableColumn<VoucherEntry, String> colDrCr;
    @FXML private TableColumn<VoucherEntry, String> colLedger;
    @FXML private TableColumn<VoucherEntry, String> colDebit;
    @FXML private TableColumn<VoucherEntry, String> colCredit;

    @FXML private Label lblTotalDebit;
    @FXML private Label lblTotalCredit;
    @FXML private Label lblDiff;
    @FXML private Label lblInvCount;
    @FXML private TextField txtNarration;
    @FXML private Button btnCancelAlter;
    @FXML private Button btnSaveVoucher;
    @FXML private Label lblStatus;

    @FXML private TableView<Voucher> tblRecent;
    @FXML private TableColumn<Voucher, String> colVchNo;
    @FXML private TableColumn<Voucher, String> colVchType;
    @FXML private TableColumn<Voucher, String> colVchDate;
    @FXML private TableColumn<Voucher, String> colVchAmount;
    @FXML private TableColumn<Voucher, String> colVchStatus;

    private final ObservableList<VoucherEntry> draftLines = FXCollections.observableArrayList();
    private final List<VoucherInventoryEntry> draftInventoryLines = new ArrayList<>();
    private ApplicationContext context;
    private VoucherParentType currentVoucherType = VoucherParentType.PAYMENT;
    private Long editingVoucherId = null;
    private int editingLineIndex = -1;

    public void initializeContext(ApplicationContext context, VoucherParentType initialType) {
        this.context = context;
        dpVoucherDate.setValue(LocalDate.now());
        context.getActiveSession().ifPresent(s -> txtPosStateCode.setText(s.getProfile().stateCode()));

        cmbDrCr.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.setConverter(new StringConverter<>() {
            @Override public String toString(DrCr d) { return d == null ? "" : d.getLabel(); }
            @Override public DrCr fromString(String s) { return null; }
        });

        SearchableComboBoxSupport.install(cmbLedger, l -> l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.install(cmbStockItem, i -> i.name() + " [GST " + MoneyUtils.scaleDisplay(i.gstRate()) + "%]");

        colDrCr.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().entryType().getLabel()));
        colLedger.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().ledgerName()));
        colDebit.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().entryType() == DrCr.DR ? IndianCurrencyFormatter.format(c.getValue().amount()) : ""));
        colDebit.getStyleClass().add("money-cell");
        colCredit.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().entryType() == DrCr.CR ? IndianCurrencyFormatter.format(c.getValue().amount()) : ""));
        colCredit.getStyleClass().add("money-cell");
        tblLines.setItems(draftLines);

        colVchNo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherNumber()));
        colVchType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherTypeCode().getDisplayName()));
        colVchDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherDate().toString()));
        colVchAmount.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().totalAmount())));
        colVchAmount.getStyleClass().add("money-cell");
        colVchStatus.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().status().name()));

        tblLines.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() && event.getCode() == KeyCode.A) {
                onSaveVoucher();
                event.consume();
            }
        });
        txtNarration.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() && event.getCode() == KeyCode.A) {
                onSaveVoucher();
                event.consume();
            }
        });
        tblLines.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tblLines.getSelectionModel().getSelectedItem() != null) {
                onEditSelectedLine();
            }
        });
        tblRecent.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tblRecent.getSelectionModel().getSelectedItem() != null) {
                onAlterSelected();
            }
        });
        tblRecent.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && tblRecent.getSelectionModel().getSelectedItem() != null) {
                onAlterSelected();
                event.consume();
            } else if (event.isAltDown() && (event.getCode() == KeyCode.DIGIT2 || event.getCode() == KeyCode.NUMPAD2)) {
                onDuplicateSelected();
                event.consume();
            } else if (event.isAltDown() && event.getCode() == KeyCode.X) {
                onCancelSelected();
                event.consume();
            }
        });

        setVoucherType(initialType != null ? initialType : VoucherParentType.PAYMENT);
    }

    public void setVoucherType(VoucherParentType type) {
        if (type == null) return;
        this.currentVoucherType = type;
        lblVoucherHeader.setText(type.getDisplayName() + " Voucher");
        lblVoucherBadge.setText(type.getShortcut());

        boolean isGstVoucher = type == VoucherParentType.SALES || type == VoucherParentType.PURCHASE
                || type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE;
        boolean showInventory = isGstVoucher || type == VoucherParentType.STOCK_JOURNAL;

        lblPosState.setVisible(isGstVoucher);
        lblPosState.setManaged(isGstVoucher);
        txtPosStateCode.setVisible(isGstVoucher);
        txtPosStateCode.setManaged(isGstVoucher);

        inventoryGstBar.setVisible(showInventory);
        inventoryGstBar.setManaged(showInventory);
        btnAddStockItem.setText(type == VoucherParentType.STOCK_JOURNAL ? "Add Stock Movement" : "Add Item + GST");

        switch (type) {
            case CONTRA -> {
                lblVoucherHint.setText("Cash / Bank transfers only");
                txtRefNo.setPromptText("Cheque / Cash / UTR Ref");
                cmbDrCr.setValue(DrCr.CR);
            }
            case PAYMENT -> {
                lblVoucherHint.setText("Money paid via Cash or Bank");
                txtRefNo.setPromptText("Cheque / UTR / UPI Ref");
                cmbDrCr.setValue(DrCr.DR);
            }
            case RECEIPT -> {
                lblVoucherHint.setText("Money received into Cash or Bank");
                txtRefNo.setPromptText("Cheque / UTR / UPI Ref");
                cmbDrCr.setValue(DrCr.CR);
            }
            case JOURNAL -> {
                lblVoucherHint.setText("Adjustment & non-cash entries");
                txtRefNo.setPromptText("Memo / Adjustment Ref");
                cmbDrCr.setValue(DrCr.DR);
            }
            case SALES, DEBIT_NOTE -> {
                lblVoucherHint.setText("GST Outward Supply");
                txtRefNo.setPromptText("PO / Dispatch / Original Inv #");
                cmbDrCr.setValue(DrCr.DR);
            }
            case PURCHASE, CREDIT_NOTE -> {
                lblVoucherHint.setText("GST Inward / Return");
                txtRefNo.setPromptText("Supplier Invoice #");
                cmbDrCr.setValue(DrCr.CR);
            }
            case STOCK_JOURNAL -> {
                lblVoucherHint.setText("Inventory In/Out movement");
                txtRefNo.setPromptText("Transfer / Batch Ref");
                cmbDrCr.setValue(DrCr.DR);
            }
        }

        refreshMastersAndRecent();
    }

    private void refreshMastersAndRecent() {
        context.createAccountMasterService().ifPresent(acctService -> {
            List<Ledger> ledgers = acctService.listActiveLedgers();
            if (currentVoucherType == VoucherParentType.CONTRA) {
                ledgers = ledgers.stream()
                        .filter(l -> ContraVoucherStrategy.CASH_BANK_GROUPS.contains(l.groupName()))
                        .toList();
            }
            SearchableComboBoxSupport.setItems(cmbLedger, ledgers);
            if (!ledgers.isEmpty() && cmbLedger.getValue() == null) {
                cmbLedger.getSelectionModel().selectFirst();
            }
        });
        context.createInventoryMasterService().ifPresent(invService -> {
            List<StockItem> items = invService.listActiveItems();
            SearchableComboBoxSupport.setItems(cmbStockItem, items);
            if (!items.isEmpty() && cmbStockItem.getValue() == null) {
                cmbStockItem.getSelectionModel().selectFirst();
            }
        });
        context.createVoucherService().ifPresent(vchService ->
                tblRecent.setItems(FXCollections.observableArrayList(vchService.listRecentVouchers(50))));
    }

    @FXML
    private void onQuickCreateLedger() {
        Optional<Ledger> created = QuickLedgerModal.showAndWait(
                context,
                cmbLedger.getScene() != null ? cmbLedger.getScene().getWindow() : null,
                cmbLedger
        );
        created.ifPresent(ledger -> {
            refreshMastersAndRecent();
            cmbLedger.getItems().stream()
                    .filter(l -> l.id() == ledger.id())
                    .findFirst()
                    .ifPresent(l -> cmbLedger.setValue(l));
        });
    }

    @FXML
    private void onAddInventoryLine() {
        Optional<StockItem> itemOpt = SearchableComboBoxSupport.requireValidSelection(cmbStockItem);
        if (itemOpt.isEmpty()) {
            lblStatus.setText("Select a valid Stock Item from the list.");
            cmbStockItem.requestFocus();
            return;
        }
        StockItem item = itemOpt.get();
        try {
            BigDecimal qty = MoneyUtils.of(txtItemQty.getText());
            BigDecimal rate = MoneyUtils.of(txtItemRate.getText());
            if (!MoneyUtils.isPositive(qty) || !MoneyUtils.isPositive(rate)) {
                lblStatus.setText("Enter positive Qty and Rate.");
                return;
            }
            BigDecimal taxable = MoneyUtils.multiply(qty, rate);
            String companyState = context.getActiveSession().map(s -> s.getProfile().stateCode()).orElse("19");
            GstSplit split = GstTaxCalculator.calculate(taxable, item.gstRate(), companyState, txtPosStateCode.getText());
            MovementType movement = (currentVoucherType == VoucherParentType.PURCHASE
                    || currentVoucherType == VoucherParentType.CREDIT_NOTE)
                    ? MovementType.IN : MovementType.OUT;

            draftInventoryLines.add(new VoucherInventoryEntry(
                    0L, draftInventoryLines.size() + 1, item.id(), item.name(), null,
                    movement, qty, rate, MoneyUtils.ZERO, taxable, item.hsnSacCode(),
                    item.gstRate(), split.cgstAmount(), split.sgstAmount(), split.igstAmount()
            ));

            lblInvCount.setText("Items: " + draftInventoryLines.size());
            txtItemQty.clear();
            txtItemRate.clear();
            txtAmount.setText(MoneyUtils.scaleDisplay(split.invoiceTotal()).toPlainString());
            lblStatus.setText(String.format("Added %s | Taxable: ₹ %s | %s | Total: ₹ %s",
                    item.name(),
                    IndianCurrencyFormatter.format(split.taxableValue()),
                    split.intraState()
                            ? "CGST ₹ " + IndianCurrencyFormatter.format(split.cgstAmount())
                            + " + SGST ₹ " + IndianCurrencyFormatter.format(split.sgstAmount())
                            : "IGST ₹ " + IndianCurrencyFormatter.format(split.igstAmount()),
                    IndianCurrencyFormatter.format(split.invoiceTotal())));
        } catch (Exception ex) {
            lblStatus.setText("Invalid item qty/rate: " + ex.getMessage());
        }
    }

    @FXML
    private void onAddLine() {
        Optional<Ledger> ledgerOpt = SearchableComboBoxSupport.requireValidSelection(cmbLedger);
        if (ledgerOpt.isEmpty()) {
            lblStatus.setText("Select a valid Ledger from the list.");
            cmbLedger.requestFocus();
            return;
        }
        if (cmbDrCr.getValue() == null) {
            lblStatus.setText("Select Dr or Cr.");
            cmbDrCr.requestFocus();
            return;
        }
        Ledger ledger = ledgerOpt.get();
        try {
            BigDecimal amount = MoneyUtils.of(txtAmount.getText());
            if (!MoneyUtils.isPositive(amount)) {
                lblStatus.setText("Amount must be greater than zero.");
                return;
            }
            VoucherEntry entry = new VoucherEntry(
                    0L,
                    editingLineIndex >= 0 ? editingLineIndex + 1 : draftLines.size() + 1,
                    ledger.id(),
                    ledger.name(),
                    cmbDrCr.getValue(),
                    amount,
                    null,
                    null,
                    null,
                    null
            );
            if (editingLineIndex >= 0 && editingLineIndex < draftLines.size()) {
                draftLines.set(editingLineIndex, entry);
                editingLineIndex = -1;
                btnAddOrUpdateLine.setText("Add Line");
            } else {
                draftLines.add(entry);
            }
            txtAmount.clear();
            cmbDrCr.setValue(cmbDrCr.getValue().opposite());
            updateTotals();
            lblStatus.setText("");
        } catch (Exception ex) {
            lblStatus.setText("Invalid amount: " + ex.getMessage());
        }
    }

    @FXML
    private void onEditSelectedLine() {
        int idx = tblLines.getSelectionModel().getSelectedIndex();
        if (idx < 0) {
            lblStatus.setText("Select a line in the voucher table to edit.");
            return;
        }
        VoucherEntry selected = draftLines.get(idx);
        editingLineIndex = idx;
        btnAddOrUpdateLine.setText("Update Line");
        cmbDrCr.setValue(selected.entryType());
        cmbLedger.getItems().stream()
                .filter(l -> l.id() == selected.ledgerId())
                .findFirst()
                .ifPresent(l -> cmbLedger.setValue(l));
        txtAmount.setText(MoneyUtils.scaleDisplay(selected.amount()).toPlainString());
        txtAmount.requestFocus();
        txtAmount.selectAll();
    }

    @FXML
    private void onRemoveSelectedLine() {
        VoucherEntry selected = tblLines.getSelectionModel().getSelectedItem();
        if (selected != null) {
            draftLines.remove(selected);
            editingLineIndex = -1;
            btnAddOrUpdateLine.setText("Add Line");
            updateTotals();
        }
    }

    @FXML
    private void onClearForm() {
        draftLines.clear();
        draftInventoryLines.clear();
        editingLineIndex = -1;
        btnAddOrUpdateLine.setText("Add Line");
        lblInvCount.setText("");
        txtRefNo.clear();
        txtNarration.clear();
        txtAmount.clear();
        updateTotals();
        lblStatus.setText("Form cleared.");
    }

    @FXML
    private void onCancelAlter() {
        editingVoucherId = null;
        btnCancelAlter.setVisible(false);
        btnCancelAlter.setManaged(false);
        btnSaveVoucher.setText("Save Voucher (Ctrl+A)");
        setVoucherType(currentVoucherType);
        onClearForm();
    }

    @FXML
    private void onAlterSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to alter.");
            return;
        }
        loadVoucherForAlter(selected.id());
    }

    public void loadVoucherForAlter(long voucherId) {
        context.createVoucherService().flatMap(s -> s.findById(voucherId)).ifPresent(v -> {
            boolean wasCancelled = v.status() == VoucherStatus.CANCELLED;
            setVoucherType(v.voucherTypeCode());
            editingVoucherId = v.id();
            lblVoucherHeader.setText((wasCancelled ? "Restore & Alter " : "Alter ")
                    + v.voucherTypeCode().getDisplayName() + " #" + v.voucherNumber());
            btnSaveVoucher.setText(wasCancelled ? "Restore & Save (Ctrl+A)" : "Update Voucher (Ctrl+A)");
            btnCancelAlter.setVisible(true);
            btnCancelAlter.setManaged(true);

            dpVoucherDate.setValue(v.voucherDate());
            txtRefNo.setText(v.referenceNo() == null ? "" : v.referenceNo());
            if (v.placeOfSupplyStateCode() != null) {
                txtPosStateCode.setText(v.placeOfSupplyStateCode());
            }
            txtNarration.setText(v.narration() == null ? "" : v.narration());

            draftLines.setAll(v.entries());
            draftInventoryLines.clear();
            draftInventoryLines.addAll(v.inventoryEntries());
            lblInvCount.setText(draftInventoryLines.isEmpty() ? "" : "Items: " + draftInventoryLines.size());
            updateTotals();
            lblStatus.setText("Editing " + v.voucherTypeCode().getDisplayName() + " #" + v.voucherNumber());
        });
    }

    @FXML
    private void onSaveVoucher() {
        Optional<VoucherService> serviceOpt = context.createVoucherService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1).");
            return;
        }
        try {
            Voucher draft = new Voucher(
                    editingVoucherId != null ? editingVoucherId : 0L,
                    null, 0L, currentVoucherType,
                    dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now(),
                    dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now(),
                    txtRefNo.getText(), null, null, null, txtNarration.getText(),
                    MoneyUtils.ZERO, VoucherStatus.POSTED, false, txtPosStateCode.getText(),
                    new ArrayList<>(draftLines), new ArrayList<>(draftInventoryLines)
            );
            if (editingVoucherId != null) {
                Voucher updated = serviceOpt.get().updateVoucher(editingVoucherId, draft);
                onCancelAlter();
                refreshMastersAndRecent();
                lblStatus.setText("Updated " + updated.voucherTypeCode().getDisplayName()
                        + " #" + updated.voucherNumber() + " for ₹ " + IndianCurrencyFormatter.format(updated.totalAmount()));
            } else {
                Voucher saved = serviceOpt.get().postVoucher(draft);
                onClearForm();
                refreshMastersAndRecent();
                lblStatus.setText("Saved " + saved.voucherTypeCode().getDisplayName()
                        + " #" + saved.voucherNumber() + " for ₹ " + IndianCurrencyFormatter.format(saved.totalAmount()));
            }
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }

    @FXML
    private void onCancelSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to cancel.");
            return;
        }
        context.createVoucherService().ifPresent(service -> {
            try {
                Voucher cancelled = service.cancelVoucher(selected.id());
                refreshMastersAndRecent();
                lblStatus.setText("Cancelled voucher #" + cancelled.voucherNumber() + " (balances reversed).");
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    @FXML
    private void onDuplicateSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to duplicate.");
            return;
        }
        context.createVoucherService().ifPresent(service -> {
            try {
                Voucher dup = service.duplicateVoucher(selected.id(), dpVoucherDate.getValue());
                refreshMastersAndRecent();
                lblStatus.setText("Duplicated as #" + dup.voucherNumber() + ".");
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    private void updateTotals() {
        BigDecimal totalDr = draftLines.stream()
                .filter(e -> e.entryType() == DrCr.DR)
                .map(VoucherEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        BigDecimal totalCr = draftLines.stream()
                .filter(e -> e.entryType() == DrCr.CR)
                .map(VoucherEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        BigDecimal diff = MoneyUtils.subtract(totalDr, totalCr).abs();

        lblTotalDebit.setText("Total Dr: ₹ " + IndianCurrencyFormatter.format(totalDr));
        lblTotalCredit.setText("Total Cr: ₹ " + IndianCurrencyFormatter.format(totalCr));
        lblDiff.setText("Diff: ₹ " + IndianCurrencyFormatter.format(diff));
    }
}

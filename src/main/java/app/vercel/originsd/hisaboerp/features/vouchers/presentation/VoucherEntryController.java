package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.QuickLedgerModal;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Controller for double-entry Voucher Entry (F4-F9, Ctrl+F8, Ctrl+F9, Alt+F7)
 * with Ctrl+A Save, Alt+X Cancel, Alt+2 Duplicate, and Alt+C Quick Ledger creation.
 */
public class VoucherEntryController {

    @FXML private Label lblVoucherHeader;
    @FXML private Label lblVoucherBadge;
    @FXML private DatePicker dpVoucherDate;
    @FXML private TextField txtRefNo;
    @FXML private TextField txtPosStateCode;

    @FXML private ComboBox<DrCr> cmbDrCr;
    @FXML private ComboBox<Ledger> cmbLedger;
    @FXML private TextField txtAmount;

    @FXML private TableView<VoucherEntry> tblLines;
    @FXML private TableColumn<VoucherEntry, String> colDrCr;
    @FXML private TableColumn<VoucherEntry, String> colLedger;
    @FXML private TableColumn<VoucherEntry, String> colDebit;
    @FXML private TableColumn<VoucherEntry, String> colCredit;

    @FXML private Label lblTotalDebit;
    @FXML private Label lblTotalCredit;
    @FXML private Label lblDiff;
    @FXML private TextField txtNarration;
    @FXML private Label lblStatus;

    @FXML private TableView<Voucher> tblRecent;
    @FXML private TableColumn<Voucher, String> colVchNo;
    @FXML private TableColumn<Voucher, String> colVchType;
    @FXML private TableColumn<Voucher, String> colVchDate;
    @FXML private TableColumn<Voucher, String> colVchAmount;
    @FXML private TableColumn<Voucher, String> colVchStatus;

    private final ObservableList<VoucherEntry> draftLines = FXCollections.observableArrayList();
    private ApplicationContext context;
    private VoucherParentType currentVoucherType = VoucherParentType.PAYMENT;

    public void initializeContext(ApplicationContext context, VoucherParentType initialType) {
        this.context = context;
        setVoucherType(initialType != null ? initialType : VoucherParentType.PAYMENT);

        dpVoucherDate.setValue(LocalDate.now());
        context.getActiveSession().ifPresent(s -> txtPosStateCode.setText(s.getProfile().stateCode()));

        cmbDrCr.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.setConverter(new StringConverter<>() {
            @Override public String toString(DrCr d) { return d == null ? "" : d.getLabel(); }
            @Override public DrCr fromString(String s) { return null; }
        });
        cmbDrCr.setValue(DrCr.DR);

        cmbLedger.setConverter(new StringConverter<>() {
            @Override public String toString(Ledger l) { return l == null ? "" : l.name() + " (" + l.groupName() + ")"; }
            @Override public Ledger fromString(String s) { return null; }
        });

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

        refreshMastersAndRecent();
    }

    public void setVoucherType(VoucherParentType type) {
        if (type != null) {
            this.currentVoucherType = type;
            lblVoucherHeader.setText(type.getDisplayName() + " Voucher");
            lblVoucherBadge.setText(type.getShortcut());
        }
    }

    private void refreshMastersAndRecent() {
        context.createAccountMasterService().ifPresent(acctService -> {
            List<Ledger> ledgers = acctService.listActiveLedgers();
            cmbLedger.setItems(FXCollections.observableArrayList(ledgers));
            if (!ledgers.isEmpty() && cmbLedger.getSelectionModel().isEmpty()) {
                cmbLedger.getSelectionModel().selectFirst();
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
    private void onAddLine() {
        Ledger ledger = cmbLedger.getValue();
        if (ledger == null) {
            lblStatus.setText("Select a Ledger first.");
            return;
        }
        try {
            BigDecimal amount = MoneyUtils.of(txtAmount.getText());
            if (!MoneyUtils.isPositive(amount)) {
                lblStatus.setText("Amount must be greater than zero.");
                return;
            }
            VoucherEntry entry = new VoucherEntry(
                    0L,
                    draftLines.size() + 1,
                    ledger.id(),
                    ledger.name(),
                    cmbDrCr.getValue(),
                    amount,
                    null,
                    null,
                    null,
                    null
            );
            draftLines.add(entry);
            txtAmount.clear();
            cmbDrCr.setValue(cmbDrCr.getValue().opposite());
            updateTotals();
            lblStatus.setText("");
        } catch (Exception ex) {
            lblStatus.setText("Invalid amount: " + ex.getMessage());
        }
    }

    @FXML
    private void onRemoveSelectedLine() {
        VoucherEntry selected = tblLines.getSelectionModel().getSelectedItem();
        if (selected != null) {
            draftLines.remove(selected);
            updateTotals();
        }
    }

    @FXML
    private void onClearForm() {
        draftLines.clear();
        txtRefNo.clear();
        txtNarration.clear();
        txtAmount.clear();
        updateTotals();
        lblStatus.setText("Form cleared.");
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
                    0L,
                    null,
                    0L,
                    currentVoucherType,
                    dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now(),
                    dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now(),
                    txtRefNo.getText(),
                    null,
                    null,
                    null,
                    txtNarration.getText(),
                    MoneyUtils.ZERO,
                    VoucherStatus.POSTED,
                    false,
                    txtPosStateCode.getText(),
                    new ArrayList<>(draftLines),
                    List.of()
            );
            Voucher saved = serviceOpt.get().postVoucher(draft);
            onClearForm();
            refreshMastersAndRecent();
            lblStatus.setText("Saved " + saved.voucherTypeCode().getDisplayName()
                    + " #" + saved.voucherNumber() + " for ₹ " + IndianCurrencyFormatter.format(saved.totalAmount()));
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

package app.vercel.originsd.hisaboerp.features.banking.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.banking.application.BankReconciliationService;
import app.vercel.originsd.hisaboerp.features.banking.application.BankReconciliationService.BrsEntry;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Controller for Bank Reconciliation (BRS) & Cheque Register.
 */
public class BankingController implements ViewLifecycle {

    @FXML private ComboBox<Ledger> cmbBankLedger;
    @FXML private DatePicker dpBankDate;
    @FXML private TableView<BrsEntry> tblBrs;
    @FXML private TableColumn<BrsEntry, String> colDate;
    @FXML private TableColumn<BrsEntry, String> colVchNo;
    @FXML private TableColumn<BrsEntry, String> colType;
    @FXML private TableColumn<BrsEntry, String> colBank;
    @FXML private TableColumn<BrsEntry, String> colSide;
    @FXML private TableColumn<BrsEntry, String> colAmount;
    @FXML private TableColumn<BrsEntry, String> colBankDate;
    @FXML private Label lblReconciledTotal;
    @FXML private Label lblUnreconciledTotal;
    @FXML private Label lblStatus;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        dpBankDate.setValue(LocalDate.now());

        cmbBankLedger.setConverter(new StringConverter<>() {
            @Override public String toString(Ledger l) { return l == null ? "All Bank Accounts" : l.name(); }
            @Override public Ledger fromString(String s) { return null; }
        });
        context.createAccountMasterService().ifPresent(acct -> {
            List<Ledger> banks = acct.listActiveLedgers().stream()
                    .filter(l -> "Bank Accounts".equals(l.groupName()) || "Bank OD A/c".equals(l.groupName()))
                    .toList();
            cmbBankLedger.getItems().add(null);
            cmbBankLedger.getItems().addAll(banks);
            cmbBankLedger.getSelectionModel().selectFirst();
        });
        cmbBankLedger.valueProperty().addListener((obs, o, n) -> onRefresh());

        colDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherDate().toString()));
        colVchNo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherNumber()));
        colType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherType().getDisplayName()));
        colBank.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().ledgerName()));
        colSide.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().side().getLabel()));
        colAmount.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().amount())));
        colAmount.getStyleClass().add("money-cell");
        colBankDate.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().bankReconcileDate() == null ? "Pending" : c.getValue().bankReconcileDate().toString()));

        tblBrs.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableTooltipSupport.enableCellTooltips(tblBrs);
        TooltipHelper.bindDynamicValue(cmbBankLedger, "Filter Bank Reconciliation entries by Bank Account");
        onRefresh();
    }

    @Override
    public void onShow() {
        Ledger selected = cmbBankLedger.getValue();
        context.createAccountMasterService().ifPresent(acct -> {
            List<Ledger> banks = acct.listActiveLedgers().stream()
                    .filter(l -> "Bank Accounts".equals(l.groupName())
                            || "Bank OD A/c".equals(l.groupName())
                            || "Bank OD/OCC".equals(l.groupName()))
                    .toList();
            cmbBankLedger.getItems().clear();
            cmbBankLedger.getItems().add(null);
            cmbBankLedger.getItems().addAll(banks);
            if (selected != null) {
                banks.stream().filter(b -> b.id() == selected.id()).findFirst()
                        .ifPresentOrElse(cmbBankLedger::setValue, () -> cmbBankLedger.getSelectionModel().selectFirst());
            } else {
                cmbBankLedger.getSelectionModel().selectFirst();
            }
        });
        tblBrs.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableTooltipSupport.enableCellTooltips(tblBrs);
        TooltipHelper.bindDynamicValue(cmbBankLedger, "Filter Bank Reconciliation entries by Bank Account");
        onRefresh();
    }

    @FXML
    private void onRefresh() {
        Optional<BankReconciliationService> serviceOpt = context.createBankReconciliationService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1).");
            tblBrs.setItems(FXCollections.emptyObservableList());
            return;
        }
        Long bankId = cmbBankLedger.getValue() != null ? cmbBankLedger.getValue().id() : null;
        List<BrsEntry> entries = serviceOpt.get().listBankEntries(bankId);
        tblBrs.setItems(FXCollections.observableArrayList(entries));

        BigDecimal reconciled = entries.stream()
                .filter(e -> e.bankReconcileDate() != null)
                .map(BrsEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        BigDecimal unreconciled = entries.stream()
                .filter(e -> e.bankReconcileDate() == null)
                .map(BrsEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);

        lblReconciledTotal.setText("Reconciled: ₹ " + IndianCurrencyFormatter.format(reconciled));
        lblUnreconciledTotal.setText("Unreconciled: ₹ " + IndianCurrencyFormatter.format(unreconciled));
        lblStatus.setText("Loaded " + entries.size() + " bank entry(ies).");
    }

    @FXML
    private void onMarkReconciled() {
        BrsEntry selected = tblBrs.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a bank entry row first.");
            return;
        }
        LocalDate date = dpBankDate.getValue() != null ? dpBankDate.getValue() : LocalDate.now();
        context.createBankReconciliationService().ifPresent(service -> {
            service.reconcileEntry(selected.entryId(), date);
            onRefresh();
            lblStatus.setText("Reconciled voucher #" + selected.voucherNumber() + " on " + date);
        });
    }

    @FXML
    private void onClearReconciled() {
        BrsEntry selected = tblBrs.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a bank entry row first.");
            return;
        }
        context.createBankReconciliationService().ifPresent(service -> {
            service.reconcileEntry(selected.entryId(), null);
            onRefresh();
            lblStatus.setText("Cleared reconciliation date for #" + selected.voucherNumber());
        });
    }
}

package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.DraftLedgerLine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.LedgerProjection;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.vouchers.application.BillAllocationService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator.AutoBalanceState;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator.BalanceLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherBehaviorProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strict Double-Entry Mode body controller used by Journal (F7) and any voucher
 * switched to Double-Entry / As Voucher Mode via Ctrl+H.
 * Supports Dr/Cr vs By/To labels, compound many-to-many auto-balancing,
 * Cost Centres, Bill-by-Bill, Bank Allocations, and Alt+J Statutory Adjustments.
 */
public class DoubleEntryVoucherController implements VoucherFormController {

    @FXML private HBox journalContextBar;
    @FXML private Label lblCashBankPolicy;
    @FXML private Label lblStatutoryReason;
    @FXML private Button btnStatutoryAdj;

    @FXML private Label colHdrSide;
    @FXML private Label colHdrCostCentre;
    @FXML private VBox rowsContainer;

    private final VoucherTypeRuleRegistry ruleRegistry = VoucherTypeRuleRegistry.createDefault();
    private final List<RowSlot> rowSlots = new ArrayList<>();
    private final Map<Long, SignedAmount> baseBalanceCache = new HashMap<>();

    private VoucherShellContext shell;
    private VoucherBehaviorProfile behaviorProfile;
    private List<Ledger> detailOptions = List.of();
    private List<CostCentre> costCentreOptions = List.of();
    private String statutoryReason;

    private static final class RowSlot {
        final VBox wrapper = new VBox(2);
        final HBox lineBox = new HBox(8);
        final Label lblIndex = new Label();
        final ComboBox<DrCr> cmbSide = new ComboBox<>();
        final ComboBox<Ledger> cmbLedger = new ComboBox<>();
        final Label lblRowBalanceHint = new Label();
        final ComboBox<CostCentre> cmbCostCentre = new ComboBox<>();
        final TextField txtDebit = new TextField();
        final TextField txtCredit = new TextField();
        final Button btnBillAlloc = new Button("Bills");
        final Button btnBankAlloc = new Button("Bank");
        final HBox allocBox = new HBox(4);
        final Button btnDelete = new Button("×");
        List<BillAllocation> billAllocations = List.of();
        BankAllocation lineBankAllocation;
        boolean billPrompted = false;
        boolean manualLock = false;
        boolean suppressEvents = false;
    }

    @Override
    public VoucherTemplateMode getMode() {
        return VoucherTemplateMode.DOUBLE_ENTRY;
    }

    @Override
    public void initializeForm(VoucherShellContext shellContext) {
        this.shell = shellContext;
        VoucherParentType type = shellContext.strategy().voucherType();
        this.behaviorProfile = ruleRegistry.getProfile(type);

        boolean isJournal = type == VoucherParentType.JOURNAL;
        journalContextBar.setVisible(isJournal);
        journalContextBar.setManaged(isJournal);
        TooltipHelper.bindDynamicText(lblCashBankPolicy);
        TooltipHelper.bindDynamicText(lblStatutoryReason);
        TooltipHelper.installWithShortcut(btnStatutoryAdj, "Statutory Adjustment", "Alt+J",
                "Select GST/TDS adjustment reason for this Journal entry");

        refreshMasters();
        applyF12Config(shell.configSupplier().get());
        resetForm();
    }

    @Override
    public void applyF12Config(VoucherF12Config config) {
        SideLabelStyle style = config.sideLabelStyle();
        colHdrSide.setText(style.getDisplayName());

        boolean showCc = config.showCostCentre() && shell.strategy().supportsCostCentre();
        colHdrCostCentre.setVisible(showCc);
        colHdrCostCentre.setManaged(showCc);

        if (shell.strategy().voucherType() == VoucherParentType.JOURNAL) {
            lblCashBankPolicy.setText(config.allowCashBankInJournal()
                    ? "Cash & Bank ledgers ALLOWED (F12)"
                    : "Cash & Bank ledgers blocked (toggle in F12)");
        }

        refreshMasters();

        for (RowSlot row : rowSlots) {
            row.cmbCostCentre.setVisible(showCc);
            row.cmbCostCentre.setManaged(showCc);
            row.suppressEvents = true;
            try {
                DrCr cur = row.cmbSide.getValue();
                row.cmbSide.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
                row.cmbSide.setValue(cur);
            } finally {
                row.suppressEvents = false;
            }
            refreshRowAllocationBadges(row);
        }
        shell.notifyTotalsChanged().run();
    }

    @Override
    public void refreshMasters() {
        baseBalanceCache.clear();
        shell.appContext().createAccountMasterService().ifPresent(acctService -> {
            List<Ledger> all = acctService.listActiveLedgers();
            this.detailOptions = shell.strategy().filterDetailLedgers(all, shell.configSupplier().get());
            for (RowSlot row : rowSlots) {
                Ledger prev = row.cmbLedger.getValue();
                SearchableComboBoxSupport.setItems(row.cmbLedger, detailOptions);
                if (prev != null) {
                    detailOptions.stream().filter(l -> l.id() == prev.id()).findFirst()
                            .ifPresent(row.cmbLedger::setValue);
                }
            }
        });
        shell.appContext().createVoucherQueryRepository().ifPresent(q -> {
            this.costCentreOptions = q.findAllCostCentres();
            for (RowSlot row : rowSlots) {
                CostCentre prev = row.cmbCostCentre.getValue();
                SearchableComboBoxSupport.setItems(row.cmbCostCentre, costCentreOptions);
                if (prev != null) {
                    costCentreOptions.stream().filter(c -> c.id() == prev.id()).findFirst()
                            .ifPresent(row.cmbCostCentre::setValue);
                }
            }
        });
    }

    @Override
    public void focusFirstField() {
        if (!rowSlots.isEmpty()) {
            Platform.runLater(() -> rowSlots.getFirst().cmbLedger.requestFocus());
        }
    }

    @Override
    public void focusLastField() {
        if (!rowSlots.isEmpty()) {
            Platform.runLater(() -> focusActiveAmountField(rowSlots.getLast()));
        }
    }

    @Override
    public void resetForm() {
        baseBalanceCache.clear();
        statutoryReason = null;
        lblStatutoryReason.setText("Regular Journal");
        rowsContainer.getChildren().clear();
        rowSlots.clear();
        appendRow(behaviorProfile.doubleEntryStartingSide(), null, null, null, false);
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    @Override
    public VoucherTotalsSummary computeTotals() {
        AutoBalanceState state = computeDoubleEntryState();
        SideLabelStyle style = shell.configSupplier().get().sideLabelStyle();
        boolean balanced = state.balanced() && state.hasPositiveTotal();
        return new VoucherTotalsSummary(
                state.totalDebit(),
                state.totalCredit(),
                "Total " + style.getDebitLabel() + ": ₹ " + IndianCurrencyFormatter.format(state.totalDebit()),
                "Total " + style.getCreditLabel() + ": ₹ " + IndianCurrencyFormatter.format(state.totalCredit()),
                balanced
                        ? "Balanced ✓"
                        : "Diff (" + style.format(state.nextRowSide()) + "): ₹ " + IndianCurrencyFormatter.format(state.remainingDifference()),
                "",
                balanced
        );
    }

    @Override
    public VoucherDraftData collectDraftData() {
        List<VoucherEntry> entries = new ArrayList<>();
        List<BillAllocation> allBills = new ArrayList<>();
        List<BankAllocation> allBanks = new ArrayList<>();
        Long partyLedgerId = null;
        String partyLedgerName = null;

        int lineNo = 1;
        for (RowSlot row : rowSlots) {
            boolean blankLedger = row.cmbLedger.getEditor().getText() == null
                    || row.cmbLedger.getEditor().getText().isBlank();
            BigDecimal amt = parseRowAmount(row);
            if (blankLedger && !MoneyUtils.isPositive(amt)) {
                continue;
            }
            Ledger l = SearchableComboBoxSupport.requireValidSelection(row.cmbLedger)
                    .orElseThrow(() -> {
                        row.cmbLedger.requestFocus();
                        return new AccountingValidationException("Row " + row.lblIndex.getText() + ": select a valid Ledger.");
                    });
            if (!MoneyUtils.isPositive(amt)) {
                focusActiveAmountField(row);
                throw new AccountingValidationException("Row " + row.lblIndex.getText() + ": amount must be greater than zero.");
            }
            DrCr side = row.cmbSide.getValue() != null ? row.cmbSide.getValue() : behaviorProfile.doubleEntryStartingSide();
            CostCentre cc = row.cmbCostCentre.isVisible() ? row.cmbCostCentre.getValue() : null;

            if (partyLedgerId == null && (l.billWiseEnabled()
                    || VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS.contains(l.groupName()))) {
                partyLedgerId = l.id();
                partyLedgerName = l.name();
            }

            entries.add(new VoucherEntry(
                    0L, lineNo++, l.id(), l.name(), side, amt,
                    cc != null ? cc.id() : null, null,
                    row.lineBankAllocation != null ? row.lineBankAllocation.instrumentNo() : null,
                    row.lineBankAllocation != null ? row.lineBankAllocation.instrumentDate() : null
            ));
            if (!row.billAllocations.isEmpty()) {
                allBills.addAll(row.billAllocations);
            }
            if (row.lineBankAllocation != null) {
                allBanks.add(new BankAllocation(
                        0L, 0L, null, l.id(), l.name(),
                        row.lineBankAllocation.transactionType(),
                        row.lineBankAllocation.instrumentNo(),
                        row.lineBankAllocation.instrumentDate(),
                        row.lineBankAllocation.favouringName(),
                        row.lineBankAllocation.bankName(),
                        row.lineBankAllocation.branchName(),
                        row.lineBankAllocation.utrNo(),
                        amt,
                        row.lineBankAllocation.denominationJson()
                ));
            }
        }

        return new VoucherDraftData(
                partyLedgerId, partyLedgerName, null,
                null, null, null, statutoryReason, null,
                null, null,
                entries, List.of(), List.of(), allBills, allBanks
        );
    }

    @Override
    public void hydrateFromVoucher(Voucher voucher) {
        rowsContainer.getChildren().clear();
        rowSlots.clear();
        this.statutoryReason = voucher.statutoryAdjustmentReason();
        lblStatutoryReason.setText(statutoryReason == null || statutoryReason.isBlank()
                ? "Regular Journal" : statutoryReason);

        for (VoucherEntry e : voucher.entries()) {
            Ledger l = findLedger(e.ledgerId());
            CostCentre cc = e.costCentreId() == null ? null
                    : costCentreOptions.stream().filter(c -> c.id() == e.costCentreId()).findFirst().orElse(null);
            RowSlot slot = appendRow(e.entryType(), l, e.amount(), cc, true);
            slot.billAllocations = voucher.billAllocations().stream()
                    .filter(b -> b.ledgerId() == e.ledgerId())
                    .toList();
            slot.lineBankAllocation = voucher.bankAllocations().stream()
                    .filter(b -> b.bankLedgerId() == e.ledgerId())
                    .findFirst().orElse(null);
            slot.billPrompted = !slot.billAllocations.isEmpty();
            refreshRowAllocationBadges(slot);
        }

        if (rowSlots.isEmpty()) {
            appendRow(behaviorProfile.doubleEntryStartingSide(), null, null, null, false);
        }
        baseBalanceCache.clear();
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    @Override
    public VoucherTransferState extractTransferState() {
        List<VoucherEntry> entries = new ArrayList<>();
        List<BillAllocation> bills = new ArrayList<>();
        List<BankAllocation> banks = new ArrayList<>();
        int lineNo = 1;
        for (RowSlot row : rowSlots) {
            Ledger l = row.cmbLedger.getValue();
            BigDecimal amt = parseRowAmount(row);
            if (l != null && MoneyUtils.isPositive(amt)) {
                DrCr side = row.cmbSide.getValue() != null ? row.cmbSide.getValue() : behaviorProfile.doubleEntryStartingSide();
                CostCentre cc = row.cmbCostCentre.getValue();
                entries.add(new VoucherEntry(0L, lineNo++, l.id(), l.name(), side, amt,
                        cc != null ? cc.id() : null, null, null, null));
                bills.addAll(row.billAllocations);
                if (row.lineBankAllocation != null) banks.add(row.lineBankAllocation);
            }
        }
        return new VoucherTransferState(
                null, null, null, null, null, statutoryReason, null,
                entries, List.of(), bills, banks
        );
    }

    @Override
    public void hydrateFromTransfer(VoucherTransferState transfer) {
        if (transfer == null) {
            resetForm();
            return;
        }
        Voucher stub = new Voucher(
                0L, null, 0L, shell.strategy().voucherType(),
                shell.voucherDateSupplier().get(), shell.voucherDateSupplier().get(),
                null, null, null, null, null, MoneyUtils.ZERO, null, false, null,
                transfer.entries(), List.of(), getMode(),
                null, null, null, transfer.statutoryAdjustmentReason(), null,
                List.of(), transfer.billAllocations(), transfer.bankAllocations()
        );
        hydrateFromVoucher(stub);
    }

    @Override
    public void handleAltJAction() {
        if (shell.strategy().voucherType() == VoucherParentType.JOURNAL) {
            onStatutoryAdjustmentClick();
        }
    }

    @Override
    public void notifyMasterCreated(Ledger ledger) {
        refreshMasters();
        if (ledger == null) return;
        for (RowSlot row : rowSlots) {
            if (row.cmbLedger.isFocused() || row.cmbLedger.getEditor().isFocused()) {
                detailOptions.stream().filter(l -> l.id() == ledger.id()).findFirst()
                        .ifPresent(l -> {
                            row.cmbLedger.setValue(l);
                            row.cmbLedger.requestFocus();
                        });
                return;
            }
        }
    }

    @FXML
    private void onAddRowClick() {
        AutoBalanceState state = computeDoubleEntryState();
        RowSlot row = appendRow(state.nextRowSide(), null,
                MoneyUtils.isPositive(state.remainingDifference()) ? state.remainingDifference() : null,
                null, false);
        Platform.runLater(() -> row.cmbLedger.requestFocus());
        shell.notifyTotalsChanged().run();
    }

    @FXML
    private void onStatutoryAdjustmentClick() {
        StatutoryAdjustmentDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                btnStatutoryAdj,
                statutoryReason
        ).ifPresent(reason -> {
            this.statutoryReason = reason.isBlank() ? null : reason;
            lblStatutoryReason.setText(this.statutoryReason == null ? "Regular Journal" : this.statutoryReason);
            shell.statusPublisher().accept(this.statutoryReason == null
                    ? "Cleared statutory adjustment reason."
                    : "Statutory Adjustment: " + this.statutoryReason);
        });
    }

    private RowSlot appendRow(
            DrCr side,
            Ledger preselectedLedger,
            BigDecimal prefilledAmount,
            CostCentre preselectedCc,
            boolean manualLock
    ) {
        RowSlot row = new RowSlot();
        row.manualLock = manualLock;
        row.wrapper.getStyleClass().add("voucher-grid-row");
        row.lineBox.setAlignment(Pos.CENTER_LEFT);

        row.lblIndex.setPrefWidth(26);
        row.lblIndex.setMinWidth(26);
        row.lblIndex.getStyleClass().add("secondary-text");

        row.cmbSide.setPrefWidth(78);
        row.cmbSide.setMinWidth(78);
        row.cmbSide.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        row.cmbSide.setConverter(new StringConverter<>() {
            @Override public String toString(DrCr d) {
                return shell.configSupplier().get().sideLabelStyle().format(d);
            }
            @Override public DrCr fromString(String s) { return null; }
        });
        row.cmbSide.setValue(side != null ? side : behaviorProfile.doubleEntryStartingSide());

        HBox.setHgrow(row.cmbLedger, Priority.ALWAYS);
        row.cmbLedger.setMaxWidth(Double.MAX_VALUE);
        row.cmbLedger.setPromptText("Select Ledger...");
        SearchableComboBoxSupport.install(row.cmbLedger, this::formatLedgerDisplay);
        SearchableComboBoxSupport.setItems(row.cmbLedger, detailOptions);
        if (preselectedLedger != null) {
            row.cmbLedger.setValue(preselectedLedger);
        }

        row.lblRowBalanceHint.getStyleClass().add("balance-hint-label");
        row.lblRowBalanceHint.setStyle("-fx-padding: 0 0 0 112;");

        row.cmbCostCentre.setPrefWidth(120);
        row.cmbCostCentre.setMinWidth(120);
        row.cmbCostCentre.setPromptText("Cost Centre");
        SearchableComboBoxSupport.install(row.cmbCostCentre, cc -> cc == null ? "" : cc.name());
        SearchableComboBoxSupport.setItems(row.cmbCostCentre, costCentreOptions);
        if (preselectedCc != null) {
            row.cmbCostCentre.setValue(preselectedCc);
        }
        boolean showCc = shell.configSupplier().get().showCostCentre() && shell.strategy().supportsCostCentre();
        row.cmbCostCentre.setVisible(showCc);
        row.cmbCostCentre.setManaged(showCc);

        row.txtDebit.setPrefWidth(125);
        row.txtDebit.setMinWidth(125);
        row.txtDebit.setAlignment(Pos.CENTER_RIGHT);
        row.txtDebit.setPromptText("0.00");

        row.txtCredit.setPrefWidth(125);
        row.txtCredit.setMinWidth(125);
        row.txtCredit.setAlignment(Pos.CENTER_RIGHT);
        row.txtCredit.setPromptText("0.00");

        if (prefilledAmount != null && MoneyUtils.isPositive(prefilledAmount)) {
            String formatted = MoneyUtils.scaleDisplay(prefilledAmount).toPlainString();
            if (row.cmbSide.getValue() == DrCr.DR) row.txtDebit.setText(formatted);
            else row.txtCredit.setText(formatted);
        }

        row.btnBillAlloc.getStyleClass().add("top-icon-btn");
        row.btnBillAlloc.setFocusTraversable(false);
        row.btnBillAlloc.setOnAction(e -> openBillDialogForRow(row));

        row.btnBankAlloc.getStyleClass().add("top-icon-btn");
        row.btnBankAlloc.setFocusTraversable(false);
        row.btnBankAlloc.setOnAction(e -> openBankDialogForRow(row));

        row.allocBox.setPrefWidth(112);
        row.allocBox.setMinWidth(112);
        row.allocBox.setAlignment(Pos.CENTER);
        row.allocBox.getChildren().addAll(row.btnBillAlloc, row.btnBankAlloc);

        row.btnDelete.getStyleClass().add("top-icon-btn");
        row.btnDelete.setPrefWidth(28);
        row.btnDelete.setMinWidth(28);
        row.btnDelete.setFocusTraversable(false);
        row.btnDelete.setOnAction(e -> removeRow(row));

        row.lineBox.getChildren().addAll(
                row.lblIndex, row.cmbSide, row.cmbLedger, row.cmbCostCentre,
                row.txtDebit, row.txtCredit, row.allocBox, row.btnDelete
        );
        row.wrapper.getChildren().addAll(row.lineBox, row.lblRowBalanceHint);

        wireRowBehavior(row);
        rowSlots.add(row);
        rowsContainer.getChildren().add(row.wrapper);
        renumberRows();
        syncRowAmountFieldStates(row);
        refreshRowAllocationBadges(row);
        updateRowBalanceHint(row);
        return row;
    }

    private void wireRowBehavior(RowSlot row) {
        row.cmbSide.valueProperty().addListener((obs, oldSide, newSide) -> {
            if (row.suppressEvents || newSide == null) return;
            String carried = row.txtDebit.getText().isBlank() ? row.txtCredit.getText() : row.txtDebit.getText();
            row.suppressEvents = true;
            try {
                row.txtDebit.clear();
                row.txtCredit.clear();
                if (newSide == DrCr.DR) row.txtDebit.setText(carried);
                else row.txtCredit.setText(carried);
                syncRowAmountFieldStates(row);
            } finally {
                row.suppressEvents = false;
            }
            recalculateTrailingRowAfterEdit(rowSlots.indexOf(row));
            updateAllBalanceHints();
            shell.notifyTotalsChanged().run();
        });

        row.cmbSide.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !row.cmbSide.isShowing()) {
                row.cmbLedger.requestFocus();
                event.consume();
            }
        });

        row.cmbLedger.valueProperty().addListener((obs, oldL, newL) -> {
            if (oldL == null || newL == null || oldL.id() != newL.id()) {
                row.billAllocations = List.of();
                row.lineBankAllocation = null;
                row.billPrompted = false;
            }
            refreshRowAllocationBadges(row);
            updateAllBalanceHints();
        });

        row.cmbLedger.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !row.cmbLedger.isShowing()) {
                onLedgerCellEnter(row);
                event.consume();
            } else if (event.getCode() == KeyCode.BACK_SPACE
                    && (row.cmbLedger.getEditor().getText() == null || row.cmbLedger.getEditor().getText().isEmpty())) {
                int idx = rowSlots.indexOf(row);
                if (idx > 0) {
                    focusActiveAmountField(rowSlots.get(idx - 1));
                } else {
                    row.cmbSide.requestFocus();
                }
                event.consume();
            }
        });

        wireAmountField(row, row.txtDebit);
        wireAmountField(row, row.txtCredit);
    }

    private void wireAmountField(RowSlot row, TextField field) {
        field.textProperty().addListener((obs, o, n) -> {
            if (row.suppressEvents) return;
            row.manualLock = true;
            recalculateTrailingRowAfterEdit(rowSlots.indexOf(row));
            updateAllBalanceHints();
            shell.notifyTotalsChanged().run();
        });

        field.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                onAmountCellEnter(row, field);
                event.consume();
            } else if (event.getCode() == KeyCode.BACK_SPACE
                    && (field.getText() == null || field.getText().isEmpty())) {
                row.cmbLedger.requestFocus();
                event.consume();
            }
        });
    }

    private void onLedgerCellEnter(RowSlot row) {
        int index = rowSlots.indexOf(row);
        String text = row.cmbLedger.getEditor().getText();
        boolean blank = text == null || text.isBlank();

        if (blank && index > 0) {
            AutoBalanceState state = computeDoubleEntryState();
            if (state.balanced() && state.hasPositiveTotal()) {
                removeEmptyTrailingRow(row);
                shell.focusNarrationAction().run();
                return;
            }
        }
        if (SearchableComboBoxSupport.requireValidSelection(row.cmbLedger).isEmpty()) {
            shell.statusPublisher().accept("Select a valid Ledger (or press Alt+C to create one).");
            row.cmbLedger.requestFocus();
            return;
        }
        shell.statusPublisher().accept("");
        focusActiveAmountField(row);
    }

    private void onAmountCellEnter(RowSlot row, TextField field) {
        int index = rowSlots.indexOf(row);
        String raw = field.getText() == null ? "" : field.getText().trim();
        if (raw.isEmpty() && index > 0) {
            AutoBalanceState state = computeDoubleEntryState();
            if (state.balanced() && state.hasPositiveTotal()) {
                shell.focusNarrationAction().run();
                return;
            }
        }
        BigDecimal parsed = parseRowAmount(row);
        if (!MoneyUtils.isPositive(parsed)) {
            shell.statusPublisher().accept("Amount must be greater than zero.");
            field.selectAll();
            return;
        }
        Optional<Ledger> ledgerOpt = SearchableComboBoxSupport.requireValidSelection(row.cmbLedger);
        if (ledgerOpt.isEmpty()) {
            shell.statusPublisher().accept("Select a valid Ledger first.");
            row.cmbLedger.requestFocus();
            return;
        }
        Ledger ledger = ledgerOpt.get();
        shell.statusPublisher().accept("");

        if (shell.strategy().supportsBillWise()
                && shell.configSupplier().get().enableBillByBill()
                && ledger.billWiseEnabled()
                && !row.billPrompted) {
            row.billPrompted = true;
            openBillDialogForRow(row);
        }

        if (shell.strategy().supportsBankAllocation()
                && isBankLedger(ledger)
                && row.lineBankAllocation == null) {
            openBankDialogForRow(row);
        }

        recalculateTrailingRowAfterEdit(index);
        AutoBalanceState state = computeDoubleEntryState();
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();

        if (state.balanced() && state.hasPositiveTotal()) {
            trimBlankTrailingRows();
            shell.notifyTotalsChanged().run();
            Platform.runLater(() -> shell.focusNarrationAction().run());
            return;
        }

        if (index + 1 < rowSlots.size()) {
            RowSlot next = rowSlots.get(index + 1);
            if (!next.manualLock) {
                applyAutoBalanceToRow(next, state.nextRowSide(), state.remainingDifference());
                shell.notifyTotalsChanged().run();
            }
            Platform.runLater(() -> next.cmbLedger.requestFocus());
        } else {
            RowSlot next = appendRow(state.nextRowSide(), null, state.remainingDifference(), null, false);
            shell.notifyTotalsChanged().run();
            Platform.runLater(() -> next.cmbLedger.requestFocus());
        }
    }

    private CompanyFeatures activeFeatures() {
        return shell != null && shell.appContext() != null
                ? shell.appContext().getActiveSession().map(s -> CompanyFeatures.fromProfile(s.getProfile())).orElse(CompanyFeatures.defaults())
                : CompanyFeatures.defaults();
    }

    private void openBillDialogForRow(RowSlot row) {
        if (!activeFeatures().enableBillByBill()) {
            return;
        }
        Ledger ledger = row.cmbLedger.getValue();
        BigDecimal amt = parseRowAmount(row);
        if (ledger == null || !MoneyUtils.isPositive(amt)) return;
        Long excludeVoucherId = shell.editingVoucherIdSupplier() != null
                ? shell.editingVoucherIdSupplier().get()
                : null;
        List<PendingBill> pending = shell.appContext().createVoucherQueryRepository()
                .map(q -> new BillAllocationService(q).findPendingBills(ledger.id(), excludeVoucherId))
                .orElse(List.of());
        DrCr side = row.cmbSide.getValue() != null ? row.cmbSide.getValue() : behaviorProfile.doubleEntryStartingSide();

        BillAllocationDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                row.cmbSide.getValue() == DrCr.DR ? row.txtDebit : row.txtCredit,
                ledger, side, amt, shell.voucherDateSupplier().get(), pending, row.billAllocations
        ).ifPresent(allocs -> {
            row.billAllocations = allocs;
            refreshRowAllocationBadges(row);
        });
    }

    private void openBankDialogForRow(RowSlot row) {
        if (!activeFeatures().enableBankingBrs()) {
            return;
        }
        Ledger ledger = row.cmbLedger.getValue();
        BigDecimal amt = parseRowAmount(row);
        if (ledger == null || !MoneyUtils.isPositive(amt)) return;
        boolean allowDenom = shell.configSupplier().get().enableCashDenomination()
                && "Cash-in-Hand".equalsIgnoreCase(ledger.groupName());
        BankAllocationDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                row.cmbSide.getValue() == DrCr.DR ? row.txtDebit : row.txtCredit,
                shell.strategy().voucherType(),
                ledger, amt, shell.voucherDateSupplier().get(),
                allowDenom, row.lineBankAllocation
        ).ifPresent(alloc -> {
            row.lineBankAllocation = alloc;
            refreshRowAllocationBadges(row);
        });
    }

    private void refreshRowAllocationBadges(RowSlot row) {
        Ledger l = row.cmbLedger.getValue();
        boolean showBills = l != null && l.billWiseEnabled() && shell.strategy().supportsBillWise();
        boolean showBank = l != null && shell.strategy().supportsBankAllocation() && isBankLedger(l);

        row.btnBillAlloc.setVisible(showBills);
        row.btnBillAlloc.setManaged(showBills);
        row.btnBillAlloc.setText(row.billAllocations.isEmpty() ? "Bills" : "Bills (" + row.billAllocations.size() + ")");

        row.btnBankAlloc.setVisible(showBank);
        row.btnBankAlloc.setManaged(showBank);
        row.btnBankAlloc.setText(row.lineBankAllocation == null ? "Bank" : "Bank ✓");
    }

    private void recalculateTrailingRowAfterEdit(int editedIndex) {
        if (editedIndex < 0 || rowSlots.size() < 2) return;
        List<BalanceLine> snapshot = snapshotBalanceLines();
        List<BalanceLine> recalculated = AutoBalanceCalculator.recalculateAfterEdit(
                snapshot, editedIndex, behaviorProfile.doubleEntryStartingSide());
        int lastIdx = rowSlots.size() - 1;
        RowSlot trailing = rowSlots.get(lastIdx);
        BalanceLine newTrailing = recalculated.get(lastIdx);
        if (!trailing.manualLock) {
            applyAutoBalanceToRow(trailing, newTrailing.side(), newTrailing.amount());
        }
    }

    private void applyAutoBalanceToRow(RowSlot row, DrCr side, BigDecimal amount) {
        row.suppressEvents = true;
        try {
            row.cmbSide.setValue(side);
            row.txtDebit.clear();
            row.txtCredit.clear();
            if (MoneyUtils.isPositive(amount)) {
                String text = MoneyUtils.scaleDisplay(amount).toPlainString();
                if (side == DrCr.DR) row.txtDebit.setText(text);
                else row.txtCredit.setText(text);
            }
            syncRowAmountFieldStates(row);
        } finally {
            row.suppressEvents = false;
        }
    }

    private void syncRowAmountFieldStates(RowSlot row) {
        boolean isDebit = row.cmbSide.getValue() != DrCr.CR;
        row.txtDebit.setDisable(!isDebit);
        row.txtCredit.setDisable(isDebit);
    }

    private void focusActiveAmountField(RowSlot row) {
        if (row.cmbSide.getValue() != DrCr.CR) {
            row.txtDebit.requestFocus();
            Platform.runLater(() -> row.txtDebit.selectAll());
        } else {
            row.txtCredit.requestFocus();
            Platform.runLater(() -> row.txtCredit.selectAll());
        }
    }

    private void updateAllBalanceHints() {
        List<DraftLedgerLine> draftLines = collectDraftLedgerLines();
        for (RowSlot row : rowSlots) {
            updateRowBalanceHint(row, draftLines);
        }
    }

    private void updateRowBalanceHint(RowSlot row) {
        updateRowBalanceHint(row, collectDraftLedgerLines());
    }

    private void updateRowBalanceHint(RowSlot row, List<DraftLedgerLine> draftLines) {
        Ledger l = row.cmbLedger.getValue();
        if (l == null) {
            row.lblRowBalanceHint.setText("");
            return;
        }
        LedgerProjection proj = VoucherBalancePreviewHelper.computeProjection(
                shell, baseBalanceCache, l, draftLines);
        row.lblRowBalanceHint.setText(VoucherBalancePreviewHelper.formatHint(shell, proj));
    }

    private List<DraftLedgerLine> collectDraftLedgerLines() {
        List<DraftLedgerLine> lines = new ArrayList<>();
        for (RowSlot row : rowSlots) {
            Ledger l = row.cmbLedger.getValue();
            BigDecimal amt = parseRowAmount(row);
            if (l != null && MoneyUtils.isPositive(amt)) {
                DrCr side = row.cmbSide.getValue() != null ? row.cmbSide.getValue() : DrCr.DR;
                lines.add(new DraftLedgerLine(l.id(), side, amt));
            }
        }
        return lines;
    }

    private void removeRow(RowSlot row) {
        if (rowSlots.size() <= 1) {
            row.suppressEvents = true;
            try {
                row.cmbLedger.setValue(null);
                row.cmbLedger.getEditor().clear();
                row.txtDebit.clear();
                row.txtCredit.clear();
                row.billAllocations = List.of();
                row.lineBankAllocation = null;
                row.manualLock = false;
            } finally {
                row.suppressEvents = false;
            }
            refreshRowAllocationBadges(row);
            updateAllBalanceHints();
            shell.notifyTotalsChanged().run();
            return;
        }
        rowSlots.remove(row);
        rowsContainer.getChildren().remove(row.wrapper);
        renumberRows();
        if (rowSlots.size() >= 2) {
            recalculateTrailingRowAfterEdit(0);
        }
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    private void removeEmptyTrailingRow(RowSlot row) {
        int idx = rowSlots.indexOf(row);
        if (idx > 0 && idx == rowSlots.size() - 1
                && (row.cmbLedger.getEditor().getText() == null || row.cmbLedger.getEditor().getText().isBlank())
                && !MoneyUtils.isPositive(parseRowAmount(row))) {
            rowSlots.remove(row);
            rowsContainer.getChildren().remove(row.wrapper);
            renumberRows();
        }
    }

    private void trimBlankTrailingRows() {
        while (rowSlots.size() > 1) {
            RowSlot last = rowSlots.get(rowSlots.size() - 1);
            boolean emptyLedger = SearchableComboBoxSupport.requireValidSelection(last.cmbLedger).isEmpty();
            boolean zeroAmt = !MoneyUtils.isPositive(parseRowAmount(last));
            if (emptyLedger && zeroAmt) {
                rowSlots.remove(last);
                rowsContainer.getChildren().remove(last.wrapper);
            } else {
                break;
            }
        }
        renumberRows();
    }

    private void renumberRows() {
        for (int i = 0; i < rowSlots.size(); i++) {
            rowSlots.get(i).lblIndex.setText(String.valueOf(i + 1));
        }
    }

    private List<BalanceLine> snapshotBalanceLines() {
        List<BalanceLine> lines = new ArrayList<>(rowSlots.size());
        for (RowSlot row : rowSlots) {
            DrCr side = row.cmbSide.getValue() != null ? row.cmbSide.getValue() : behaviorProfile.doubleEntryStartingSide();
            lines.add(new BalanceLine(side, parseRowAmount(row), row.manualLock));
        }
        return lines;
    }

    private AutoBalanceState computeDoubleEntryState() {
        return AutoBalanceCalculator.calculateState(snapshotBalanceLines(), behaviorProfile.doubleEntryStartingSide());
    }

    private BigDecimal parseRowAmount(RowSlot row) {
        TextField active = row.cmbSide.getValue() != DrCr.CR ? row.txtDebit : row.txtCredit;
        String text = active.getText();
        if (text == null || text.isBlank()) return MoneyUtils.ZERO;
        try {
            return MoneyUtils.scaleInternal(MoneyUtils.of(text.trim()));
        } catch (Exception ignored) {
            return MoneyUtils.ZERO;
        }
    }

    private Ledger findLedger(long ledgerId) {
        return detailOptions.stream().filter(l -> l.id() == ledgerId).findFirst().orElse(null);
    }

    private static boolean isBankLedger(Ledger l) {
        return l != null && l.groupName() != null
                && ("Bank Accounts".equalsIgnoreCase(l.groupName())
                || "Bank OD A/c".equalsIgnoreCase(l.groupName())
                || "Bank OD/OCC".equalsIgnoreCase(l.groupName()));
    }

    private String formatLedgerDisplay(Ledger l) {
        return l == null ? "" : l.name() + " (" + l.groupName() + ")";
    }
}

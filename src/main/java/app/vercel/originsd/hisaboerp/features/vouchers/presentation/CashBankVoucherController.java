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
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper.SingleEntryDraft;
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper.SingleEntryLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherBehaviorProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;
import javafx.application.Platform;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Express Single-Entry Mode body controller for Contra (F4), Payment (F5), and Receipt (F6).
 * Features live Current & Projected Closing balance display, Bill-by-Bill modal triggers,
 * and Bank Allocation / Cash Denomination support.
 */
public class CashBankVoucherController implements VoucherFormController {

    @FXML private Label lblHeaderAccount;
    @FXML private ComboBox<Ledger> cmbHeaderAccount;
    @FXML private Button btnHeaderBankDetails;
    @FXML private Label lblHeaderBalanceHint;
    @FXML private Label lblHeaderBankSummary;

    @FXML private Label colHdrParticulars;
    @FXML private Label colHdrCostCentre;
    @FXML private VBox rowsContainer;

    private final VoucherTypeRuleRegistry ruleRegistry = VoucherTypeRuleRegistry.createDefault();
    private final List<RowSlot> rowSlots = new ArrayList<>();
    private final Map<Long, SignedAmount> baseBalanceCache = new HashMap<>();

    private VoucherShellContext shell;
    private VoucherBehaviorProfile behaviorProfile;
    private List<Ledger> headerOptions = List.of();
    private List<Ledger> detailOptions = List.of();
    private List<CostCentre> costCentreOptions = List.of();
    private BankAllocation headerBankAllocation;
    private boolean bankPromptShownForCurrentHeader = false;

    private static final class RowSlot {
        final VBox wrapper = new VBox(2);
        final HBox lineBox = new HBox(8);
        final Label lblIndex = new Label();
        final ComboBox<Ledger> cmbLedger = new ComboBox<>();
        final Label lblRowBalanceHint = new Label();
        final ComboBox<CostCentre> cmbCostCentre = new ComboBox<>();
        final TextField txtAmount = new TextField();
        final Button btnBillAlloc = new Button("Bills");
        final Button btnBankAlloc = new Button("Bank");
        final HBox allocBox = new HBox(4);
        final Button btnDelete = new Button("×");
        List<BillAllocation> billAllocations = List.of();
        BankAllocation lineBankAllocation;
        boolean billPrompted = false;
        boolean suppressEvents = false;
    }

    @Override
    public VoucherTemplateMode getMode() {
        return VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY;
    }

    @Override
    public void initializeForm(VoucherShellContext shellContext) {
        this.shell = shellContext;
        VoucherParentType type = shellContext.strategy().voucherType();
        this.behaviorProfile = ruleRegistry.getProfile(type);

        lblHeaderAccount.setText(behaviorProfile.singleEntryHeaderLabel());
        colHdrParticulars.setText(switch (type) {
            case CONTRA -> "Source Account (Cash / Bank — Credited)";
            case PAYMENT -> "Particulars (Expense / Party — Debited)";
            case RECEIPT -> "Particulars (Customer / Income — Credited)";
            default -> "Particulars (Account)";
        });

        SearchableComboBoxSupport.install(cmbHeaderAccount, this::formatLedgerDisplay);
        TooltipHelper.bindDynamicValue(cmbHeaderAccount, "Select Cash or Bank Account (Alt+C to create)");
        TooltipHelper.bindDynamicText(lblHeaderBalanceHint);
        TooltipHelper.bindDynamicText(lblHeaderBankSummary);
        TooltipHelper.install(btnHeaderBankDetails, "Configure Cheque / NEFT / RTGS / UPI / Denomination details");
        cmbHeaderAccount.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (oldVal == null || newVal == null || oldVal.id() != newVal.id()) {
                headerBankAllocation = null;
                bankPromptShownForCurrentHeader = false;
            }
            updateHeaderBalanceAndBankControls();
        });
        cmbHeaderAccount.getEditor().focusedProperty().addListener((obs, w, f) -> {
            if (f) shell.quickMasterRequestHandler();
        });
        cmbHeaderAccount.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !cmbHeaderAccount.isShowing()) {
                if (SearchableComboBoxSupport.requireValidSelection(cmbHeaderAccount).isPresent()
                        && !rowSlots.isEmpty()) {
                    rowSlots.getFirst().cmbLedger.requestFocus();
                    event.consume();
                }
            }
        });

        refreshMasters();
        applyF12Config(shell.configSupplier().get());
        resetForm();
    }

    @Override
    public void applyF12Config(VoucherF12Config config) {
        boolean showCc = config.showCostCentre() && shell.strategy().supportsCostCentre();
        colHdrCostCentre.setVisible(showCc);
        colHdrCostCentre.setManaged(showCc);
        for (RowSlot row : rowSlots) {
            row.cmbCostCentre.setVisible(showCc);
            row.cmbCostCentre.setManaged(showCc);
        }
        updateHeaderBalanceAndBankControls();
    }

    @Override
    public void refreshMasters() {
        baseBalanceCache.clear();
        shell.appContext().createAccountMasterService().ifPresent(acctService -> {
            List<Ledger> all = acctService.listActiveLedgers();
            this.headerOptions = shell.strategy().filterHeaderLedgers(all);
            this.detailOptions = shell.strategy().filterDetailLedgers(all, shell.configSupplier().get());

            Ledger prevHeader = cmbHeaderAccount.getValue();
            SearchableComboBoxSupport.setItems(cmbHeaderAccount, headerOptions);
            if (prevHeader != null) {
                headerOptions.stream().filter(l -> l.id() == prevHeader.id()).findFirst()
                        .ifPresent(cmbHeaderAccount::setValue);
            } else if (!headerOptions.isEmpty()) {
                cmbHeaderAccount.getSelectionModel().selectFirst();
            }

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
        updateAllBalanceHints();
    }

    @Override
    public void focusFirstField() {
        Platform.runLater(() -> cmbHeaderAccount.requestFocus());
    }

    @Override
    public void focusLastField() {
        if (!rowSlots.isEmpty()) {
            Platform.runLater(() -> rowSlots.getLast().txtAmount.requestFocus());
        } else {
            focusFirstField();
        }
    }

    @Override
    public void resetForm() {
        baseBalanceCache.clear();
        headerBankAllocation = null;
        bankPromptShownForCurrentHeader = false;
        rowsContainer.getChildren().clear();
        rowSlots.clear();
        appendRow(null, null, null);
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    @Override
    public VoucherTotalsSummary computeTotals() {
        BigDecimal total = computeLinesTotal();
        String hdrSide = shell.configSupplier().get().sideLabelStyle().format(behaviorProfile.singleEntryHeaderSide());
        String lineSide = shell.configSupplier().get().sideLabelStyle().format(behaviorProfile.singleEntryLineSide());
        boolean valid = MoneyUtils.isPositive(total);
        return new VoucherTotalsSummary(
                total,
                total,
                "Header " + hdrSide + ": ₹ " + IndianCurrencyFormatter.format(total),
                "Lines " + lineSide + ": ₹ " + IndianCurrencyFormatter.format(total),
                valid ? "Balanced ✓" : "Enter Line Amount",
                "",
                valid
        );
    }

    @Override
    public VoucherDraftData collectDraftData() {
        Optional<Ledger> headerOpt = SearchableComboBoxSupport.requireValidSelection(cmbHeaderAccount);
        if (headerOpt.isEmpty()) {
            cmbHeaderAccount.requestFocus();
            throw new AccountingValidationException("Select a valid Header Cash/Bank Account.");
        }
        Ledger header = headerOpt.get();

        List<SingleEntryLine> simpleLines = new ArrayList<>();
        List<VoucherEntry> detailedEntries = new ArrayList<>();
        List<BillAllocation> allBills = new ArrayList<>();
        List<BankAllocation> allBanks = new ArrayList<>();

        DrCr headerSide = behaviorProfile.singleEntryHeaderSide();
        DrCr lineSide = behaviorProfile.singleEntryLineSide();
        BigDecimal total = MoneyUtils.ZERO;
        int lineNo = 1;

        for (RowSlot row : rowSlots) {
            boolean blankLedger = row.cmbLedger.getEditor().getText() == null
                    || row.cmbLedger.getEditor().getText().isBlank();
            BigDecimal amt = parseAmount(row.txtAmount);
            if (blankLedger && !MoneyUtils.isPositive(amt)) {
                continue;
            }
            Ledger lineLedger = SearchableComboBoxSupport.requireValidSelection(row.cmbLedger)
                    .orElseThrow(() -> {
                        row.cmbLedger.requestFocus();
                        return new AccountingValidationException("Row " + row.lblIndex.getText() + ": select a valid Ledger.");
                    });
            if (!MoneyUtils.isPositive(amt)) {
                row.txtAmount.requestFocus();
                throw new AccountingValidationException("Row " + row.lblIndex.getText() + ": enter a positive amount.");
            }
            if (lineLedger.id() == header.id()) {
                row.cmbLedger.requestFocus();
                throw new AccountingValidationException("Row ledger cannot be the same as Header Account (" + header.name() + ").");
            }

            simpleLines.add(new SingleEntryLine(lineLedger.id(), lineLedger.name(), amt));
            CostCentre cc = row.cmbCostCentre.isVisible() ? row.cmbCostCentre.getValue() : null;
            detailedEntries.add(new VoucherEntry(
                    0L, lineNo++, lineLedger.id(), lineLedger.name(), lineSide, amt,
                    cc != null ? cc.id() : null, null,
                    row.lineBankAllocation != null ? row.lineBankAllocation.instrumentNo() : null,
                    row.lineBankAllocation != null ? row.lineBankAllocation.instrumentDate() : null
            ));
            total = MoneyUtils.add(total, amt);

            if (!row.billAllocations.isEmpty()) {
                allBills.addAll(row.billAllocations);
            }
            if (row.lineBankAllocation != null) {
                allBanks.add(new BankAllocation(
                        0L, 0L, null, lineLedger.id(), lineLedger.name(),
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

        // Validate via SingleEntryToDoubleEntryMapper invariants
        SingleEntryToDoubleEntryMapper.expand(behaviorProfile, header.id(), header.name(), simpleLines);

        // Append Header Cash/Bank balancing entry
        detailedEntries.add(new VoucherEntry(
                0L, lineNo, header.id(), header.name(), headerSide, total, null, null,
                headerBankAllocation != null ? headerBankAllocation.instrumentNo() : null,
                headerBankAllocation != null ? headerBankAllocation.instrumentDate() : null
        ));

        if (headerBankAllocation != null) {
            allBanks.add(new BankAllocation(
                    0L, 0L, null, header.id(), header.name(),
                    headerBankAllocation.transactionType(),
                    headerBankAllocation.instrumentNo(),
                    headerBankAllocation.instrumentDate(),
                    headerBankAllocation.favouringName(),
                    headerBankAllocation.bankName(),
                    headerBankAllocation.branchName(),
                    headerBankAllocation.utrNo(),
                    total,
                    headerBankAllocation.denominationJson()
            ));
        }

        return new VoucherDraftData(
                header.id(), header.name(), null,
                null, null, null, null, null,
                headerBankAllocation != null && (shell.referenceNoSupplier().get() == null || shell.referenceNoSupplier().get().isBlank())
                        ? headerBankAllocation.instrumentNo() : null,
                headerBankAllocation != null ? headerBankAllocation.instrumentDate() : null,
                detailedEntries, List.of(), List.of(), allBills, allBanks
        );
    }

    @Override
    public void hydrateFromVoucher(Voucher voucher) {
        baseBalanceCache.clear();
        rowsContainer.getChildren().clear();
        rowSlots.clear();
        headerBankAllocation = null;
        bankPromptShownForCurrentHeader = true;

        Optional<SingleEntryDraft> draftOpt = SingleEntryToDoubleEntryMapper.tryExtractSingleEntryDraft(voucher, behaviorProfile);
        if (draftOpt.isPresent()) {
            SingleEntryDraft draft = draftOpt.get();
            headerOptions.stream().filter(l -> l.id() == draft.headerLedgerId()).findFirst()
                    .ifPresent(cmbHeaderAccount::setValue);

            voucher.bankAllocations().stream()
                    .filter(b -> b.bankLedgerId() == draft.headerLedgerId())
                    .findFirst()
                    .ifPresent(b -> headerBankAllocation = b);

            List<VoucherEntry> detailVoucherEntries = voucher.entries().stream()
                    .filter(e -> e.entryType() == behaviorProfile.singleEntryLineSide())
                    .toList();

            for (int i = 0; i < draft.lines().size(); i++) {
                SingleEntryLine line = draft.lines().get(i);
                Ledger ledger = findDetailLedger(line.ledgerId());
                RowSlot slot = appendRow(ledger, line.amount(), null);
                if (i < detailVoucherEntries.size()) {
                    Long ccId = detailVoucherEntries.get(i).costCentreId();
                    if (ccId != null) {
                        costCentreOptions.stream().filter(c -> c.id() == ccId).findFirst()
                                .ifPresent(slot.cmbCostCentre::setValue);
                    }
                }
                slot.billAllocations = voucher.billAllocations().stream()
                        .filter(b -> b.ledgerId() == line.ledgerId())
                        .toList();
                slot.lineBankAllocation = voucher.bankAllocations().stream()
                        .filter(b -> b.bankLedgerId() == line.ledgerId())
                        .findFirst().orElse(null);
                slot.billPrompted = !slot.billAllocations.isEmpty();
                refreshRowAllocationBadges(slot);
            }
        }

        if (rowSlots.isEmpty()) {
            appendRow(null, null, null);
        }
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    @Override
    public VoucherTransferState extractTransferState() {
        List<VoucherEntry> entries = new ArrayList<>();
        List<BillAllocation> bills = new ArrayList<>();
        List<BankAllocation> banks = new ArrayList<>();
        Ledger header = cmbHeaderAccount.getValue();
        DrCr headerSide = behaviorProfile.singleEntryHeaderSide();
        DrCr lineSide = behaviorProfile.singleEntryLineSide();

        BigDecimal total = MoneyUtils.ZERO;
        int lineNo = 1;
        for (RowSlot row : rowSlots) {
            Ledger l = row.cmbLedger.getValue();
            BigDecimal amt = parseAmount(row.txtAmount);
            if (l != null && MoneyUtils.isPositive(amt)) {
                CostCentre cc = row.cmbCostCentre.getValue();
                entries.add(new VoucherEntry(0L, lineNo++, l.id(), l.name(), lineSide, amt,
                        cc != null ? cc.id() : null, null, null, null));
                total = MoneyUtils.add(total, amt);
                bills.addAll(row.billAllocations);
                if (row.lineBankAllocation != null) banks.add(row.lineBankAllocation);
            }
        }
        if (header != null && MoneyUtils.isPositive(total)) {
            entries.add(new VoucherEntry(0L, lineNo, header.id(), header.name(), headerSide, total, null, null, null, null));
        }
        if (headerBankAllocation != null) banks.add(headerBankAllocation);

        return new VoucherTransferState(
                header, null, null, null, null, null, null,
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
                null, null,
                transfer.partyOrHeaderLedger() != null ? transfer.partyOrHeaderLedger().id() : null,
                transfer.partyOrHeaderLedger() != null ? transfer.partyOrHeaderLedger().name() : null,
                null, MoneyUtils.ZERO, null, false, null,
                transfer.entries(), List.of(), getMode(),
                null, null, null, null, null,
                List.of(), transfer.billAllocations(), transfer.bankAllocations()
        );
        hydrateFromVoucher(stub);
    }

    @Override
    public void notifyMasterCreated(Ledger ledger) {
        refreshMasters();
        if (ledger == null) return;
        if (VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS.contains(ledger.groupName())) {
            headerOptions.stream().filter(l -> l.id() == ledger.id()).findFirst()
                    .ifPresent(cmbHeaderAccount::setValue);
        }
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
        RowSlot row = appendRow(null, null, null);
        Platform.runLater(() -> row.cmbLedger.requestFocus());
        shell.notifyTotalsChanged().run();
    }

    @FXML
    private void onHeaderBankDetailsClick() {
        Ledger header = cmbHeaderAccount.getValue();
        if (header == null) return;
        BigDecimal total = computeLinesTotal();
        boolean allowDenom = shell.configSupplier().get().enableCashDenomination()
                && "Cash-in-Hand".equalsIgnoreCase(header.groupName());
        BankAllocationDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                cmbHeaderAccount,
                shell.strategy().voucherType(),
                header,
                total,
                shell.voucherDateSupplier().get(),
                allowDenom,
                headerBankAllocation
        ).ifPresent(alloc -> {
            this.headerBankAllocation = alloc;
            updateHeaderBalanceAndBankControls();
        });
    }

    private RowSlot appendRow(Ledger preselectedLedger, BigDecimal prefilledAmount, CostCentre preselectedCc) {
        RowSlot row = new RowSlot();
        row.wrapper.getStyleClass().add("voucher-grid-row");
        row.lineBox.setAlignment(Pos.CENTER_LEFT);

        row.lblIndex.setPrefWidth(26);
        row.lblIndex.setMinWidth(26);
        row.lblIndex.getStyleClass().add("secondary-text");

        HBox.setHgrow(row.cmbLedger, Priority.ALWAYS);
        row.cmbLedger.setMaxWidth(Double.MAX_VALUE);
        row.cmbLedger.setPromptText("Select Account / Party / Expense...");
        SearchableComboBoxSupport.install(row.cmbLedger, this::formatLedgerDisplay);
        SearchableComboBoxSupport.setItems(row.cmbLedger, detailOptions);
        if (preselectedLedger != null) {
            row.cmbLedger.setValue(preselectedLedger);
        }

        row.lblRowBalanceHint.getStyleClass().add("balance-hint-label");
        row.lblRowBalanceHint.setStyle("-fx-padding: 0 0 0 34;");

        row.cmbCostCentre.setPrefWidth(130);
        row.cmbCostCentre.setMinWidth(130);
        row.cmbCostCentre.setPromptText("Cost Centre");
        SearchableComboBoxSupport.install(row.cmbCostCentre, cc -> cc == null ? "" : cc.name());
        SearchableComboBoxSupport.setItems(row.cmbCostCentre, costCentreOptions);
        if (preselectedCc != null) {
            row.cmbCostCentre.setValue(preselectedCc);
        }
        boolean showCc = shell.configSupplier().get().showCostCentre() && shell.strategy().supportsCostCentre();
        row.cmbCostCentre.setVisible(showCc);
        row.cmbCostCentre.setManaged(showCc);

        row.txtAmount.setPrefWidth(135);
        row.txtAmount.setMinWidth(135);
        row.txtAmount.setAlignment(Pos.CENTER_RIGHT);
        row.txtAmount.setPromptText("0.00");
        if (prefilledAmount != null && MoneyUtils.isPositive(prefilledAmount)) {
            row.txtAmount.setText(MoneyUtils.scaleDisplay(prefilledAmount).toPlainString());
        }

        row.btnBillAlloc.getStyleClass().add("top-icon-btn");
        row.btnBillAlloc.setFocusTraversable(false);
        row.btnBillAlloc.setOnAction(e -> openBillDialogForRow(row));

        row.btnBankAlloc.getStyleClass().add("top-icon-btn");
        row.btnBankAlloc.setFocusTraversable(false);
        row.btnBankAlloc.setOnAction(e -> openBankDialogForRow(row));

        row.allocBox.setPrefWidth(120);
        row.allocBox.setMinWidth(120);
        row.allocBox.setAlignment(Pos.CENTER);
        row.allocBox.getChildren().addAll(row.btnBillAlloc, row.btnBankAlloc);

        row.btnDelete.getStyleClass().add("top-icon-btn");
        row.btnDelete.setPrefWidth(28);
        row.btnDelete.setMinWidth(28);
        row.btnDelete.setFocusTraversable(false);
        row.btnDelete.setOnAction(e -> removeRow(row));

        row.lineBox.getChildren().addAll(
                row.lblIndex, row.cmbLedger, row.cmbCostCentre, row.txtAmount, row.allocBox, row.btnDelete
        );
        row.wrapper.getChildren().addAll(row.lineBox, row.lblRowBalanceHint);

        wireRowEvents(row);
        rowSlots.add(row);
        rowsContainer.getChildren().add(row.wrapper);
        renumberRows();
        refreshRowAllocationBadges(row);
        updateRowBalanceHint(row);
        return row;
    }

    private void wireRowEvents(RowSlot row) {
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
                onLedgerEnter(row);
                event.consume();
            } else if (event.getCode() == KeyCode.BACK_SPACE
                    && (row.cmbLedger.getEditor().getText() == null || row.cmbLedger.getEditor().getText().isEmpty())) {
                int idx = rowSlots.indexOf(row);
                if (idx > 0) {
                    rowSlots.get(idx - 1).txtAmount.requestFocus();
                } else {
                    cmbHeaderAccount.requestFocus();
                }
                event.consume();
            }
        });

        row.txtAmount.textProperty().addListener((obs, o, n) -> {
            if (row.suppressEvents) return;
            updateAllBalanceHints();
            shell.notifyTotalsChanged().run();
        });

        row.txtAmount.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                onAmountEnter(row);
                event.consume();
            } else if (event.getCode() == KeyCode.BACK_SPACE
                    && (row.txtAmount.getText() == null || row.txtAmount.getText().isEmpty())) {
                row.cmbLedger.requestFocus();
                event.consume();
            }
        });
    }

    private void onLedgerEnter(RowSlot row) {
        int index = rowSlots.indexOf(row);
        String text = row.cmbLedger.getEditor().getText();
        boolean blank = text == null || text.isBlank();

        if (blank && index > 0 && hasAnyPositiveLine()) {
            removeTrailingBlankRow(row);
            maybePromptHeaderBankAllocation();
            shell.focusNarrationAction().run();
            return;
        }
        Optional<Ledger> sel = SearchableComboBoxSupport.requireValidSelection(row.cmbLedger);
        if (sel.isEmpty()) {
            shell.statusPublisher().accept("Select a valid Ledger (or press Alt+C to create one).");
            row.cmbLedger.requestFocus();
            return;
        }
        shell.statusPublisher().accept("");
        row.txtAmount.requestFocus();
        Platform.runLater(() -> row.txtAmount.selectAll());
    }

    private void onAmountEnter(RowSlot row) {
        int index = rowSlots.indexOf(row);
        String raw = row.txtAmount.getText() == null ? "" : row.txtAmount.getText().trim();
        if (raw.isEmpty() && index > 0 && hasAnyPositiveLine()) {
            maybePromptHeaderBankAllocation();
            shell.focusNarrationAction().run();
            return;
        }
        BigDecimal amt = parseAmount(row.txtAmount);
        if (!MoneyUtils.isPositive(amt)) {
            shell.statusPublisher().accept("Enter a positive amount.");
            row.txtAmount.selectAll();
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

        // Bill-by-Bill prompt for Party ledgers when F12 enables bill-by-bill
        if (shell.strategy().supportsBillWise()
                && shell.configSupplier().get().enableBillByBill()
                && ledger.billWiseEnabled()
                && !row.billPrompted) {
            row.billPrompted = true;
            openBillDialogForRow(row);
        }

        // Contra Bank line prompt if Bank ledger is in grid
        if (shell.strategy().voucherType() == VoucherParentType.CONTRA
                && isBankLedger(ledger)
                && row.lineBankAllocation == null) {
            openBankDialogForRow(row);
        }

        shell.notifyTotalsChanged().run();
        if (index + 1 < rowSlots.size()) {
            rowSlots.get(index + 1).cmbLedger.requestFocus();
        } else {
            RowSlot next = appendRow(null, null, null);
            Platform.runLater(() -> next.cmbLedger.requestFocus());
        }
    }

    private void maybePromptHeaderBankAllocation() {
        Ledger header = cmbHeaderAccount.getValue();
        if (header != null && isBankLedger(header) && headerBankAllocation == null && !bankPromptShownForCurrentHeader) {
            bankPromptShownForCurrentHeader = true;
            onHeaderBankDetailsClick();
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
        BigDecimal amt = parseAmount(row.txtAmount);
        if (ledger == null || !MoneyUtils.isPositive(amt)) {
            shell.statusPublisher().accept("Select a Party ledger and positive amount before Bill Allocation.");
            return;
        }
        Long excludeVoucherId = shell.editingVoucherIdSupplier() != null
                ? shell.editingVoucherIdSupplier().get()
                : null;
        List<PendingBill> pending = shell.appContext().createVoucherQueryRepository()
                .map(q -> new BillAllocationService(q).findPendingBills(ledger.id(), excludeVoucherId))
                .orElse(List.of());

        BillAllocationDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                row.txtAmount,
                ledger,
                behaviorProfile.singleEntryLineSide(),
                amt,
                shell.voucherDateSupplier().get(),
                pending,
                row.billAllocations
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
        BigDecimal amt = parseAmount(row.txtAmount);
        if (ledger == null || !MoneyUtils.isPositive(amt)) return;
        boolean allowDenom = shell.configSupplier().get().enableCashDenomination()
                && "Cash-in-Hand".equalsIgnoreCase(ledger.groupName());
        BankAllocationDialog.showAndWait(
                shell.appContext(),
                shell.windowSupplier().get(),
                row.txtAmount,
                shell.strategy().voucherType(),
                ledger,
                amt,
                shell.voucherDateSupplier().get(),
                allowDenom,
                row.lineBankAllocation
        ).ifPresent(alloc -> {
            row.lineBankAllocation = alloc;
            refreshRowAllocationBadges(row);
        });
    }

    private void refreshRowAllocationBadges(RowSlot row) {
        Ledger l = row.cmbLedger.getValue();
        boolean showBills = l != null && l.billWiseEnabled() && shell.strategy().supportsBillWise();
        boolean showBank = l != null && (isBankLedger(l) ||
                (shell.configSupplier().get().enableCashDenomination() && "Cash-in-Hand".equalsIgnoreCase(l.groupName())));

        row.btnBillAlloc.setVisible(showBills);
        row.btnBillAlloc.setManaged(showBills);
        row.btnBillAlloc.setText(row.billAllocations.isEmpty() ? "Bills" : "Bills (" + row.billAllocations.size() + ")");

        row.btnBankAlloc.setVisible(showBank);
        row.btnBankAlloc.setManaged(showBank);
        row.btnBankAlloc.setText(row.lineBankAllocation == null ? "Bank" : "Bank ✓");
    }

    private void updateAllBalanceHints() {
        List<DraftLedgerLine> draftLines = collectDraftLedgerLines();
        updateHeaderBalanceAndBankControls(draftLines);
        for (RowSlot row : rowSlots) {
            updateRowBalanceHint(row, draftLines);
        }
    }

    private void updateHeaderBalanceAndBankControls() {
        updateHeaderBalanceAndBankControls(collectDraftLedgerLines());
    }

    private void updateHeaderBalanceAndBankControls(List<DraftLedgerLine> draftLines) {
        Ledger header = cmbHeaderAccount.getValue();
        if (header == null) {
            lblHeaderBalanceHint.setText("Select Cash or Bank account to view balance");
            btnHeaderBankDetails.setVisible(false);
            btnHeaderBankDetails.setManaged(false);
            lblHeaderBankSummary.setText("");
            return;
        }
        LedgerProjection proj = VoucherBalancePreviewHelper.computeProjection(
                shell, baseBalanceCache, header, draftLines);
        lblHeaderBalanceHint.setText(VoucherBalancePreviewHelper.formatHint(shell, proj));

        boolean bankControlsVisible = isBankLedger(header)
                || (shell.configSupplier().get().enableCashDenomination() && "Cash-in-Hand".equalsIgnoreCase(header.groupName()));
        btnHeaderBankDetails.setVisible(bankControlsVisible);
        btnHeaderBankDetails.setManaged(bankControlsVisible);
        lblHeaderBankSummary.setText(headerBankAllocation == null ? ""
                : headerBankAllocation.transactionType().getDisplayName()
                + (headerBankAllocation.instrumentNo() != null ? " #" + headerBankAllocation.instrumentNo() : ""));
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
        BigDecimal total = MoneyUtils.ZERO;
        for (RowSlot row : rowSlots) {
            Ledger l = row.cmbLedger.getValue();
            BigDecimal amt = parseAmount(row.txtAmount);
            if (l != null && MoneyUtils.isPositive(amt)) {
                lines.add(new DraftLedgerLine(l.id(), behaviorProfile.singleEntryLineSide(), amt));
                total = MoneyUtils.add(total, amt);
            }
        }
        Ledger header = cmbHeaderAccount.getValue();
        if (header != null && MoneyUtils.isPositive(total)) {
            lines.add(new DraftLedgerLine(header.id(), behaviorProfile.singleEntryHeaderSide(), total));
        }
        return lines;
    }

    private void removeRow(RowSlot row) {
        if (rowSlots.size() <= 1) {
            row.suppressEvents = true;
            try {
                row.cmbLedger.setValue(null);
                row.cmbLedger.getEditor().clear();
                row.txtAmount.clear();
                row.billAllocations = List.of();
                row.lineBankAllocation = null;
                row.billPrompted = false;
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
        updateAllBalanceHints();
        shell.notifyTotalsChanged().run();
    }

    private void removeTrailingBlankRow(RowSlot row) {
        int idx = rowSlots.indexOf(row);
        if (idx > 0 && idx == rowSlots.size() - 1
                && (row.cmbLedger.getEditor().getText() == null || row.cmbLedger.getEditor().getText().isBlank())
                && !MoneyUtils.isPositive(parseAmount(row.txtAmount))) {
            rowSlots.remove(row);
            rowsContainer.getChildren().remove(row.wrapper);
            renumberRows();
        }
    }

    private void renumberRows() {
        for (int i = 0; i < rowSlots.size(); i++) {
            rowSlots.get(i).lblIndex.setText(String.valueOf(i + 1));
        }
    }

    private BigDecimal computeLinesTotal() {
        return rowSlots.stream()
                .map(r -> parseAmount(r.txtAmount))
                .filter(MoneyUtils::isPositive)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
    }

    private boolean hasAnyPositiveLine() {
        return rowSlots.stream().anyMatch(r ->
                SearchableComboBoxSupport.requireValidSelection(r.cmbLedger).isPresent()
                        && MoneyUtils.isPositive(parseAmount(r.txtAmount)));
    }

    private BigDecimal parseAmount(TextField tf) {
        String raw = tf.getText();
        if (raw == null || raw.isBlank()) return MoneyUtils.ZERO;
        try {
            return MoneyUtils.scaleInternal(MoneyUtils.of(raw.trim()));
        } catch (Exception ignored) {
            return MoneyUtils.ZERO;
        }
    }

    private Ledger findDetailLedger(long ledgerId) {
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

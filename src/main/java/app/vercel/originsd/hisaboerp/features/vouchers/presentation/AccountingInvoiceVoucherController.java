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
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.GstSplit;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.InvoiceTaxSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.NoteReason;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine.LineKind;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Service / Accounting Invoice Mode body controller for Sales (F8), Purchase (F9),
 * Credit Note (Ctrl+F8), and Debit Note (Ctrl+F9) without inventory items.
 */
public class AccountingInvoiceVoucherController implements VoucherFormController {

    @FXML private ComboBox<Ledger> cmbPartyLedger;
    @FXML private TextField txtPosStateCode;
    @FXML private Label lblSupplyType;
    @FXML private Label lblPartyBalanceHint;
    @FXML private Label lblCreditLimitWarning;

    @FXML private HBox supplierInvBar;
    @FXML private TextField txtSupplierInvNo;
    @FXML private DatePicker dpSupplierInvDate;

    @FXML private HBox origNoteBar;
    @FXML private TextField txtOrigInvNo;
    @FXML private DatePicker dpOrigInvDate;
    @FXML private ComboBox<NoteReason> cmbNoteReason;

    @FXML private VBox rowsContainer;
    @FXML private TextField txtRoundOff;
    @FXML private Label lblCgstLabel;
    @FXML private ComboBox<Ledger> cmbCgstLedger;
    @FXML private Label lblSgstLabel;
    @FXML private ComboBox<Ledger> cmbSgstLedger;
    @FXML private Label lblIgstLabel;
    @FXML private ComboBox<Ledger> cmbIgstLedger;
    @FXML private ComboBox<Ledger> cmbRoundOffLedger;

    @FXML private Label lblTaxableSummary;
    @FXML private Label lblTaxBreakdown;
    @FXML private Label lblGrandTotal;

    private final List<ServiceRowSlot> rowSlots = new ArrayList<>();
    private final java.util.Map<Long, SignedAmount> baseBalanceCache = new java.util.HashMap<>();

    private VoucherShellContext shell;
    private String companyStateCode = "19";
    private List<Ledger> allLedgers = List.of();
    private List<Ledger> partyOptions = List.of();
    private List<Ledger> serviceOptions = List.of();
    private List<Ledger> taxOptions = List.of();

    private static final class ServiceRowSlot {
        final VBox wrapper = new VBox(2);
        final HBox lineBox = new HBox(8);
        final Label lblIndex = new Label();
        final ComboBox<Ledger> cmbLedger = new ComboBox<>();
        final TextField txtSac = new TextField();
        final TextField txtAmount = new TextField();
        final TextField txtGstRate = new TextField("18");
        final Label lblTaxAmt = new Label("0.00");
        final Label lblRowTotal = new Label("0.00");
        final Label lblLedgerBalanceHint = new Label();
        final Button btnDelete = new Button("×");
    }

    @Override
    public VoucherTemplateMode getMode() {
        return VoucherTemplateMode.ACCOUNTING_INVOICE;
    }

    @Override
    public void initializeForm(VoucherShellContext shellContext) {
        this.shell = shellContext;
        this.companyStateCode = shellContext.appContext().getActiveSession()
                .map(s -> s.getProfile().stateCode())
                .orElse("19");

        VoucherParentType type = shell.strategy().voucherType();
        boolean isPurchase = type == VoucherParentType.PURCHASE;
        supplierInvBar.setVisible(isPurchase);
        supplierInvBar.setManaged(isPurchase);

        boolean isNote = type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE;
        origNoteBar.setVisible(isNote);
        origNoteBar.setManaged(isNote);
        cmbNoteReason.setItems(FXCollections.observableArrayList(NoteReason.values()));
        cmbNoteReason.setConverter(new StringConverter<>() {
            @Override public String toString(NoteReason r) { return r == null ? "" : r.getDisplayName(); }
            @Override public NoteReason fromString(String s) { return null; }
        });
        cmbNoteReason.setValue(NoteReason.DEFICIENCY_IN_SERVICE);

        SearchableComboBoxSupport.install(cmbPartyLedger, l -> l == null ? "" : l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.install(cmbCgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbSgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbIgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbRoundOffLedger, l -> l == null ? "" : l.name());

        TooltipHelper.bindDynamicValue(cmbPartyLedger, "Select Party / Cash / Bank Ledger (Alt+C to create)");
        TooltipHelper.bindDynamicValue(cmbCgstLedger, "Select CGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbSgstLedger, "Select SGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbIgstLedger, "Select IGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbRoundOffLedger, "Select Round-Off Ledger");
        TooltipHelper.bindDynamicValue(cmbNoteReason, "Select Credit/Debit Note statutory reason");
        TooltipHelper.bindDynamicText(lblSupplyType);
        TooltipHelper.bindDynamicText(lblPartyBalanceHint);
        TooltipHelper.bindDynamicText(lblCreditLimitWarning);
        TooltipHelper.installOnTextField(txtPosStateCode, "2-digit GST Place of Supply State Code");
        TooltipHelper.installOnTextField(txtSupplierInvNo, "Supplier Invoice / Bill Number");
        TooltipHelper.installOnTextField(txtOrigInvNo, "Original Sales/Purchase Invoice Number");
        TooltipHelper.installOnTextField(txtRoundOff, "Manual or Auto Round-Off adjustment");

        cmbPartyLedger.valueProperty().addListener((obs, o, party) -> {
            if (party != null) {
                String resolved = GstTaxCalculator.resolvePlaceOfSupplyStateCode(
                        companyStateCode, party.gstin(), party.stateCode(), null);
                if (!resolved.isBlank()) txtPosStateCode.setText(resolved);
            }
            recalculateAll();
        });
        cmbPartyLedger.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !cmbPartyLedger.isShowing()) {
                if (isPurchase) txtSupplierInvNo.requestFocus();
                else if (isNote) txtOrigInvNo.requestFocus();
                else if (!rowSlots.isEmpty()) rowSlots.getFirst().cmbLedger.requestFocus();
                event.consume();
            }
        });

        txtPosStateCode.setText(companyStateCode);
        txtPosStateCode.textProperty().addListener((o, ov, nv) -> recalculateAll());
        txtRoundOff.textProperty().addListener((o, ov, nv) -> recalculateAll());

        refreshMasters();
        resetForm();
    }

    private CompanyFeatures activeFeatures() {
        return shell != null && shell.appContext() != null
                ? shell.appContext().getActiveSession()
                .map(s -> CompanyFeatures.fromProfile(s.getProfile()))
                .orElse(CompanyFeatures.defaults())
                : CompanyFeatures.defaults();
    }

    @Override
    public void applyF12Config(VoucherF12Config config) {
        boolean gstOn = activeFeatures().enableGst();
        txtPosStateCode.setDisable(!gstOn);
        lblSupplyType.setVisible(gstOn);
        lblSupplyType.setManaged(gstOn);
        cmbCgstLedger.setDisable(!gstOn);
        cmbSgstLedger.setDisable(!gstOn);
        cmbIgstLedger.setDisable(!gstOn);
        for (ServiceRowSlot row : rowSlots) {
            row.txtSac.setDisable(!gstOn);
            row.txtGstRate.setDisable(!gstOn);
            if (!gstOn) {
                row.txtGstRate.setText("0");
            }
        }
        recalculateAll();
    }

    @Override
    public void refreshMasters() {
        baseBalanceCache.clear();
        shell.appContext().createAccountMasterService().ifPresent(acct -> {
            this.allLedgers = acct.listActiveLedgers();
            this.partyOptions = shell.strategy().filterHeaderLedgers(allLedgers);
            this.serviceOptions = VoucherTypeRuleRegistry.filterAndPrioritize(
                    allLedgers, Set.of(), shell.strategy().prioritizedDetailGroups());
            this.taxOptions = allLedgers.stream()
                    .filter(l -> "Duties & Taxes".equalsIgnoreCase(l.groupName())
                            || "Indirect Expenses".equalsIgnoreCase(l.groupName())
                            || "Indirect Incomes".equalsIgnoreCase(l.groupName()))
                    .toList();

            Ledger prevParty = cmbPartyLedger.getValue();
            SearchableComboBoxSupport.setItems(cmbPartyLedger, partyOptions);
            if (prevParty != null) {
                partyOptions.stream().filter(l -> l.id() == prevParty.id()).findFirst().ifPresent(cmbPartyLedger::setValue);
            }

            SearchableComboBoxSupport.setItems(cmbCgstLedger, taxOptions);
            SearchableComboBoxSupport.setItems(cmbSgstLedger, taxOptions);
            SearchableComboBoxSupport.setItems(cmbIgstLedger, taxOptions);
            SearchableComboBoxSupport.setItems(cmbRoundOffLedger, allLedgers);

            VoucherParentType type = shell.strategy().voucherType();
            if (cmbCgstLedger.getValue() == null) {
                cmbCgstLedger.setValue(InvoicePostingHelper.findBestTaxLedger(allLedgers, type, "cgst"));
            }
            if (cmbSgstLedger.getValue() == null) {
                cmbSgstLedger.setValue(InvoicePostingHelper.findBestTaxLedger(allLedgers, type, "sgst"));
            }
            if (cmbIgstLedger.getValue() == null) {
                cmbIgstLedger.setValue(InvoicePostingHelper.findBestTaxLedger(allLedgers, type, "igst"));
            }
            if (cmbRoundOffLedger.getValue() == null) {
                cmbRoundOffLedger.setValue(InvoicePostingHelper.findBestRoundOffLedger(allLedgers));
            }

            for (ServiceRowSlot row : rowSlots) {
                Ledger prev = row.cmbLedger.getValue();
                SearchableComboBoxSupport.setItems(row.cmbLedger, serviceOptions);
                if (prev != null) {
                    serviceOptions.stream().filter(l -> l.id() == prev.id()).findFirst().ifPresent(row.cmbLedger::setValue);
                }
            }
        });
    }

    @Override
    public void focusFirstField() {
        Platform.runLater(() -> cmbPartyLedger.requestFocus());
    }

    @Override
    public void focusLastField() {
        if (!rowSlots.isEmpty()) {
            Platform.runLater(() -> rowSlots.getLast().txtGstRate.requestFocus());
        } else {
            focusFirstField();
        }
    }

    @Override
    public void resetForm() {
        baseBalanceCache.clear();
        txtSupplierInvNo.clear();
        dpSupplierInvDate.setValue(null);
        txtOrigInvNo.clear();
        dpOrigInvDate.setValue(null);
        cmbNoteReason.setValue(NoteReason.DEFICIENCY_IN_SERVICE);
        txtRoundOff.clear();
        rowsContainer.getChildren().clear();
        rowSlots.clear();
        appendRow(null, null, null, new BigDecimal("18"));
        recalculateAll();
    }

    @Override
    public VoucherTotalsSummary computeTotals() {
        List<VoucherItemLine> lines = buildCompiledServiceLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());
        boolean valid = MoneyUtils.isPositive(summary.grandTotal());
        return new VoucherTotalsSummary(
                summary.grandTotal(), summary.grandTotal(),
                "Taxable: ₹ " + IndianCurrencyFormatter.format(summary.totalTaxable()),
                "Tax: ₹ " + IndianCurrencyFormatter.format(
                        MoneyUtils.add(summary.totalCgst(), MoneyUtils.add(summary.totalSgst(), summary.totalIgst()))),
                valid ? "Invoice Total: ₹ " + IndianCurrencyFormatter.format(summary.grandTotal()) : "Add Service Lines",
                "Services: " + lines.size(),
                valid
        );
    }

    @Override
    public VoucherDraftData collectDraftData() {
        Ledger party = SearchableComboBoxSupport.requireValidSelection(cmbPartyLedger)
                .orElseThrow(() -> {
                    cmbPartyLedger.requestFocus();
                    return new AccountingValidationException("Select a valid Party Account.");
                });

        VoucherParentType type = shell.strategy().voucherType();
        if (type == VoucherParentType.PURCHASE) {
            if (txtSupplierInvNo.getText() == null || txtSupplierInvNo.getText().isBlank()) {
                txtSupplierInvNo.requestFocus();
                throw new AccountingValidationException("Purchase voucher requires Supplier Invoice No.");
            }
            if (dpSupplierInvDate.getValue() == null) {
                dpSupplierInvDate.requestFocus();
                throw new AccountingValidationException("Purchase voucher requires Supplier Invoice Date.");
            }
        }
        String noteReasonStr = cmbNoteReason.getValue() != null ? cmbNoteReason.getValue().getDisplayName() : null;
        InvoicePostingHelper.validateNoteReference(type, txtOrigInvNo.getText(), dpOrigInvDate.getValue(), noteReasonStr);

        List<VoucherItemLine> lines = buildCompiledServiceLines(false);
        if (lines.isEmpty()) {
            throw new AccountingValidationException("Add at least one Service / Accounting line.");
        }

        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());

        if (activeFeatures().enableCreditLimitChecks()
                && type == VoucherParentType.SALES
                && MoneyUtils.isPositive(party.creditLimit())) {
            SignedAmount base = VoucherBalancePreviewHelper.computeProjection(
                    shell, baseBalanceCache, party, List.of()).baseBalance();
            SignedAmount projected = base.add(SignedAmount.of(summary.grandTotal(), DrCr.DR));
            if (projected.isDebit() && projected.magnitude().compareTo(party.creditLimit()) > 0) {
                BigDecimal over = MoneyUtils.subtract(projected.magnitude(), party.creditLimit());
                throw new AccountingValidationException(
                        "Credit Limit exceeded for '" + party.name() + "' by ₹ "
                                + IndianCurrencyFormatter.format(over)
                                + " (Limit: ₹ " + IndianCurrencyFormatter.format(party.creditLimit()) + ").");
            }
        }

        List<VoucherEntry> entries = InvoicePostingHelper.compileInvoiceEntries(
                type, party, null, lines, summary,
                cmbCgstLedger.getValue(), cmbSgstLedger.getValue(), cmbIgstLedger.getValue(), cmbRoundOffLedger.getValue()
        );

        return new VoucherDraftData(
                party.id(), party.name(), txtPosStateCode.getText(),
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? trimOrNull(txtOrigInvNo.getText()) : null,
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? dpOrigInvDate.getValue() : null,
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? noteReasonStr : null,
                null, null,
                type == VoucherParentType.PURCHASE ? trimOrNull(txtSupplierInvNo.getText()) : null,
                type == VoucherParentType.PURCHASE ? dpSupplierInvDate.getValue() : null,
                entries, List.of(), lines, List.of(), List.of()
        );
    }

    @Override
    public void hydrateFromVoucher(Voucher voucher) {
        baseBalanceCache.clear();
        if (voucher.partyLedgerId() != null) {
            partyOptions.stream().filter(l -> l.id() == voucher.partyLedgerId()).findFirst()
                    .ifPresent(cmbPartyLedger::setValue);
        }
        if (voucher.placeOfSupplyStateCode() != null && !voucher.placeOfSupplyStateCode().isBlank()) {
            txtPosStateCode.setText(voucher.placeOfSupplyStateCode());
        }
        if (voucher.voucherTypeCode() == VoucherParentType.PURCHASE) {
            txtSupplierInvNo.setText(voucher.referenceNo() == null ? "" : voucher.referenceNo());
            dpSupplierInvDate.setValue(voucher.referenceDate());
        }
        if (voucher.voucherTypeCode() == VoucherParentType.CREDIT_NOTE
                || voucher.voucherTypeCode() == VoucherParentType.DEBIT_NOTE) {
            txtOrigInvNo.setText(voucher.originalInvoiceNo() == null ? "" : voucher.originalInvoiceNo());
            dpOrigInvDate.setValue(voucher.originalInvoiceDate());
            if (voucher.noteReason() != null) {
                for (NoteReason r : NoteReason.values()) {
                    if (r.getDisplayName().equalsIgnoreCase(voucher.noteReason())) {
                        cmbNoteReason.setValue(r);
                        break;
                    }
                }
            }
        }

        rowsContainer.getChildren().clear();
        rowSlots.clear();
        for (VoucherItemLine il : voucher.itemLines()) {
            Ledger l = il.ledgerId() == null ? null
                    : serviceOptions.stream().filter(s -> s.id() == il.ledgerId()).findFirst().orElse(null);
            appendRow(l, il.hsnSacCode(), il.taxableAmount(), il.gstRate());
        }
        if (rowSlots.isEmpty()) {
            appendRow(null, null, null, new BigDecimal("18"));
        }
        for (VoucherEntry e : voucher.entries()) {
            String lower = e.ledgerName() == null ? "" : e.ledgerName().toLowerCase();
            if (lower.contains("cgst")) {
                taxOptions.stream().filter(l -> l.id() == e.ledgerId()).findFirst().ifPresent(cmbCgstLedger::setValue);
            } else if (lower.contains("sgst")) {
                taxOptions.stream().filter(l -> l.id() == e.ledgerId()).findFirst().ifPresent(cmbSgstLedger::setValue);
            } else if (lower.contains("igst")) {
                taxOptions.stream().filter(l -> l.id() == e.ledgerId()).findFirst().ifPresent(cmbIgstLedger::setValue);
            } else if (lower.contains("round")) {
                allLedgers.stream().filter(l -> l.id() == e.ledgerId()).findFirst().ifPresent(cmbRoundOffLedger::setValue);
                boolean partyIsDebit = voucher.voucherTypeCode() == VoucherParentType.SALES
                        || voucher.voucherTypeCode() == VoucherParentType.DEBIT_NOTE;
                DrCr counterSide = partyIsDebit ? DrCr.CR : DrCr.DR;
                BigDecimal signedRo = e.entryType() == counterSide ? e.amount() : e.amount().negate();
                txtRoundOff.setText(MoneyUtils.scaleDisplay(signedRo).toPlainString());
            }
        }
        recalculateAll();
    }

    @Override
    public VoucherTransferState extractTransferState() {
        List<VoucherItemLine> lines = buildCompiledServiceLines(true);
        List<VoucherEntry> entries = List.of();
        try {
            if (cmbPartyLedger.getValue() != null && !lines.isEmpty()) {
                InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                        lines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());
                if (MoneyUtils.isPositive(summary.grandTotal())) {
                    entries = InvoicePostingHelper.compileInvoiceEntries(
                            shell.strategy().voucherType(),
                            cmbPartyLedger.getValue(), null, lines, summary,
                            cmbCgstLedger.getValue(), cmbSgstLedger.getValue(),
                            cmbIgstLedger.getValue(), cmbRoundOffLedger.getValue()
                    );
                }
            }
        } catch (Exception ignored) {
        }
        return new VoucherTransferState(
                cmbPartyLedger.getValue(),
                txtPosStateCode.getText(),
                txtOrigInvNo.getText(),
                dpOrigInvDate.getValue(),
                cmbNoteReason.getValue() != null ? cmbNoteReason.getValue().getDisplayName() : null,
                null, null, entries, lines, List.of(), List.of()
        );
    }

    @Override
    public void hydrateFromTransfer(VoucherTransferState transfer) {
        if (transfer == null) {
            resetForm();
            return;
        }
        if (transfer.partyOrHeaderLedger() != null) {
            partyOptions.stream().filter(l -> l.id() == transfer.partyOrHeaderLedger().id()).findFirst()
                    .ifPresent(cmbPartyLedger::setValue);
        }
        if (transfer.placeOfSupplyStateCode() != null) {
            txtPosStateCode.setText(transfer.placeOfSupplyStateCode());
        }
        if (transfer.originalInvoiceNo() != null) txtOrigInvNo.setText(transfer.originalInvoiceNo());
        if (transfer.originalInvoiceDate() != null) dpOrigInvDate.setValue(transfer.originalInvoiceDate());
        recalculateAll();
    }

    @FXML
    private void onAddRowClick() {
        ServiceRowSlot slot = appendRow(null, null, null, new BigDecimal("18"));
        Platform.runLater(() -> slot.cmbLedger.requestFocus());
    }

    @FXML
    private void onAutoRoundOffClick() {
        List<VoucherItemLine> lines = buildCompiledServiceLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, MoneyUtils.ZERO, companyStateCode, txtPosStateCode.getText());
        BigDecimal rounded = summary.grandTotal().setScale(0, RoundingMode.HALF_UP);
        BigDecimal diff = MoneyUtils.subtract(rounded, summary.grandTotal());
        txtRoundOff.setText(MoneyUtils.scaleDisplay(diff).toPlainString());
        recalculateAll();
    }

    private ServiceRowSlot appendRow(Ledger ledger, String sac, BigDecimal amount, BigDecimal gstPct) {
        ServiceRowSlot row = new ServiceRowSlot();
        row.wrapper.getStyleClass().add("voucher-grid-row");
        row.lineBox.setAlignment(Pos.CENTER_LEFT);

        row.lblIndex.setPrefWidth(24);
        row.lblIndex.setMinWidth(24);
        row.lblIndex.getStyleClass().add("secondary-text");

        HBox.setHgrow(row.cmbLedger, Priority.ALWAYS);
        row.cmbLedger.setMaxWidth(Double.MAX_VALUE);
        row.cmbLedger.setPromptText("Service / Revenue / Expense Ledger...");
        SearchableComboBoxSupport.install(row.cmbLedger, l -> l == null ? "" : l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.setItems(row.cmbLedger, serviceOptions);
        if (ledger != null) row.cmbLedger.setValue(ledger);

        row.txtSac.setPrefWidth(78);
        row.txtSac.setMinWidth(78);
        row.txtSac.setPromptText("SAC");
        if (sac != null) row.txtSac.setText(sac);

        row.txtAmount.setPrefWidth(110);
        row.txtAmount.setMinWidth(110);
        row.txtAmount.setAlignment(Pos.CENTER_RIGHT);
        row.txtAmount.setPromptText("0.00");
        if (amount != null && MoneyUtils.isPositive(amount)) row.txtAmount.setText(MoneyUtils.scaleDisplay(amount).toPlainString());

        row.txtGstRate.setPrefWidth(58);
        row.txtGstRate.setMinWidth(58);
        row.txtGstRate.setAlignment(Pos.CENTER_RIGHT);
        if (gstPct != null) row.txtGstRate.setText(MoneyUtils.scaleDisplay(gstPct).toPlainString());

        row.lblTaxAmt.setPrefWidth(90);
        row.lblTaxAmt.setMinWidth(90);
        row.lblTaxAmt.getStyleClass().add("money-cell");

        row.lblRowTotal.setPrefWidth(105);
        row.lblRowTotal.setMinWidth(105);
        row.lblRowTotal.getStyleClass().add("money-cell");

        row.btnDelete.getStyleClass().add("top-icon-btn");
        row.btnDelete.setPrefWidth(26);
        row.btnDelete.setMinWidth(26);
        row.btnDelete.setFocusTraversable(false);
        row.btnDelete.setOnAction(e -> removeRow(row));

        row.lblLedgerBalanceHint.getStyleClass().add("balance-hint-label");
        row.lblLedgerBalanceHint.setStyle("-fx-padding: 0 0 0 32;");

        row.lineBox.getChildren().addAll(
                row.lblIndex, row.cmbLedger, row.txtSac, row.txtAmount,
                row.txtGstRate, row.lblTaxAmt, row.lblRowTotal, row.btnDelete
        );
        row.wrapper.getChildren().addAll(row.lineBox, row.lblLedgerBalanceHint);

        wireRowEvents(row);
        rowSlots.add(row);
        rowsContainer.getChildren().add(row.wrapper);
        renumberRows();
        return row;
    }

    private void wireRowEvents(ServiceRowSlot row) {
        row.cmbLedger.valueProperty().addListener((o, ov, nv) -> recalculateAll());
        row.txtAmount.textProperty().addListener((o, ov, nv) -> recalculateAll());
        row.txtGstRate.textProperty().addListener((o, ov, nv) -> recalculateAll());

        row.cmbLedger.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !row.cmbLedger.isShowing()) {
                int idx = rowSlots.indexOf(row);
                String text = row.cmbLedger.getEditor().getText();
                if ((text == null || text.isBlank()) && idx > 0 && rowSlots.stream().anyMatch(s -> s.cmbLedger.getValue() != null)) {
                    rowSlots.remove(row);
                    rowsContainer.getChildren().remove(row.wrapper);
                    renumberRows();
                    shell.focusNarrationAction().run();
                } else {
                    row.txtSac.requestFocus();
                }
                event.consume();
            }
        });
        row.txtSac.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                row.txtAmount.requestFocus();
                Platform.runLater(() -> row.txtAmount.selectAll());
                event.consume();
            }
        });
        row.txtAmount.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                int idx = rowSlots.indexOf(row);
                if (idx + 1 < rowSlots.size()) {
                    rowSlots.get(idx + 1).cmbLedger.requestFocus();
                } else {
                    ServiceRowSlot next = appendRow(null, null, null, new BigDecimal("18"));
                    Platform.runLater(() -> next.cmbLedger.requestFocus());
                }
                event.consume();
            }
        });
    }

    private void removeRow(ServiceRowSlot row) {
        if (rowSlots.size() <= 1) {
            row.cmbLedger.setValue(null);
            row.cmbLedger.getEditor().clear();
            row.txtSac.clear();
            row.txtAmount.clear();
            recalculateAll();
            return;
        }
        rowSlots.remove(row);
        rowsContainer.getChildren().remove(row.wrapper);
        renumberRows();
        recalculateAll();
    }

    private void renumberRows() {
        for (int i = 0; i < rowSlots.size(); i++) {
            rowSlots.get(i).lblIndex.setText(String.valueOf(i + 1));
        }
    }

    private void recalculateAll() {
        String pos = txtPosStateCode.getText();
        boolean intra = GstTaxCalculator.isIntraState(companyStateCode, pos);
        lblSupplyType.setText(intra ? "Intra-State (CGST+SGST)" : "Inter-State (IGST)");

        lblCgstLabel.setVisible(intra);
        lblCgstLabel.setManaged(intra);
        cmbCgstLedger.setVisible(intra);
        cmbCgstLedger.setManaged(intra);
        lblSgstLabel.setVisible(intra);
        lblSgstLabel.setManaged(intra);
        cmbSgstLedger.setVisible(intra);
        cmbSgstLedger.setManaged(intra);
        lblIgstLabel.setVisible(!intra);
        lblIgstLabel.setManaged(!intra);
        cmbIgstLedger.setVisible(!intra);
        cmbIgstLedger.setManaged(!intra);

        List<VoucherItemLine> lines = buildCompiledServiceLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, parseDecimal(txtRoundOff.getText()), companyStateCode, pos);

        lblTaxableSummary.setText("Taxable: ₹ " + IndianCurrencyFormatter.format(summary.totalTaxable()));
        lblTaxBreakdown.setText(intra
                ? "CGST: ₹ " + IndianCurrencyFormatter.format(summary.totalCgst())
                + "  |  SGST: ₹ " + IndianCurrencyFormatter.format(summary.totalSgst())
                : "IGST: ₹ " + IndianCurrencyFormatter.format(summary.totalIgst()));
        lblGrandTotal.setText("Invoice Total: ₹ " + IndianCurrencyFormatter.format(summary.grandTotal()));

        Ledger party = cmbPartyLedger.getValue();
        if (party == null) {
            lblPartyBalanceHint.setText("Select Party to view live balance & credit limit");
            lblCreditLimitWarning.setText("");
        } else {
            VoucherParentType type = shell.strategy().voucherType();
            DrCr side = (type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE) ? DrCr.DR : DrCr.CR;
            List<DraftLedgerLine> partyDraft = MoneyUtils.isPositive(summary.grandTotal())
                    ? List.of(new DraftLedgerLine(party.id(), side, summary.grandTotal()))
                    : List.of();
            LedgerProjection proj = VoucherBalancePreviewHelper.computeProjection(
                    shell, baseBalanceCache, party, partyDraft);
            lblPartyBalanceHint.setText(VoucherBalancePreviewHelper.formatHint(shell, proj));
            if (type == VoucherParentType.SALES && MoneyUtils.isPositive(party.creditLimit())
                    && proj.projectedClosing().isDebit()
                    && proj.projectedClosing().magnitude().compareTo(party.creditLimit()) > 0) {
                lblCreditLimitWarning.setText("⚠ Credit Limit (₹ "
                        + IndianCurrencyFormatter.format(party.creditLimit()) + ") Exceeded!");
            } else {
                lblCreditLimitWarning.setText("");
            }
        }

        if (shell != null) shell.notifyTotalsChanged().run();
    }

    private List<VoucherItemLine> buildCompiledServiceLines(boolean lenient) {
        List<VoucherItemLine> lines = new ArrayList<>();
        String pos = txtPosStateCode.getText();
        int lineNo = 1;

        VoucherParentType type = shell.strategy().voucherType();
        DrCr serviceSide = (type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE) ? DrCr.CR : DrCr.DR;
        List<DraftLedgerLine> serviceDraftLines = new ArrayList<>();
        for (ServiceRowSlot row : rowSlots) {
            Ledger l = row.cmbLedger.getValue();
            BigDecimal a = parseDecimal(row.txtAmount.getText());
            if (l != null && MoneyUtils.isPositive(a)) {
                serviceDraftLines.add(new DraftLedgerLine(l.id(), serviceSide, a));
            }
        }

        for (ServiceRowSlot row : rowSlots) {
            Ledger ledger = row.cmbLedger.getValue();
            BigDecimal amt = parseDecimal(row.txtAmount.getText());
            BigDecimal gstPct = parseDecimal(row.txtGstRate.getText());

            if (ledger == null) {
                row.lblLedgerBalanceHint.setText("");
                row.lblTaxAmt.setText("0.00");
                row.lblRowTotal.setText("0.00");
                if (!lenient && MoneyUtils.isPositive(amt)) {
                    throw new AccountingValidationException("Select a valid Service Ledger on row " + row.lblIndex.getText());
                }
                continue;
            }
            LedgerProjection svcProj = VoucherBalancePreviewHelper.computeProjection(
                    shell, baseBalanceCache, ledger, serviceDraftLines);
            row.lblLedgerBalanceHint.setText(VoucherBalancePreviewHelper.formatHint(shell, svcProj));
            if (!MoneyUtils.isPositive(amt)) {
                row.lblTaxAmt.setText("0.00");
                row.lblRowTotal.setText("0.00");
                if (!lenient) {
                    throw new AccountingValidationException("Enter positive amount for '" + ledger.name() + "'.");
                }
                continue;
            }
            GstSplit split = GstTaxCalculator.calculate(amt, gstPct, companyStateCode, pos);
            row.lblTaxAmt.setText(IndianCurrencyFormatter.format(split.totalTax()));
            row.lblRowTotal.setText(IndianCurrencyFormatter.format(split.invoiceTotal()));

            lines.add(new VoucherItemLine(
                    0L, lineNo++, LineKind.SERVICE,
                    null, ledger.name(), ledger.id(), ledger.name(),
                    null, null, trimOrNull(row.txtSac.getText()),
                    BigDecimal.ONE, null, amt, MoneyUtils.ZERO, amt,
                    gstPct, split.cgstAmount(), split.sgstAmount(), split.igstAmount(),
                    MoneyUtils.ZERO, split.invoiceTotal()
            ));
        }
        return lines;
    }

    private static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) return MoneyUtils.ZERO;
        try {
            return MoneyUtils.scaleInternal(MoneyUtils.of(raw.trim()));
        } catch (Exception ignored) {
            return MoneyUtils.ZERO;
        }
    }

    private static String trimOrNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}

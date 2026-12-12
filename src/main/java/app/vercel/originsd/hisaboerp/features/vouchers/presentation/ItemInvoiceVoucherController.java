package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.DraftLedgerLine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.LedgerProjection;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.StockProjection;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitConversionService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.presentation.QuickInventoryMasterModal;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.InvoiceTaxSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.LineTaxResult;
import app.vercel.originsd.hisaboerp.features.vouchers.application.InventoryMovementMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.NoteReason;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine.LineKind;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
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
import java.util.Optional;

/**
 * Item Invoice Mode body controller for Sales (F8), Purchase (F9), Credit Note (Ctrl+F8),
 * and Debit Note (Ctrl+F9). Supports live stock checks, auto CGST/SGST/IGST splits,
 * additional charges, Credit Limit warnings, and inline Alt+C master creation.
 */
public class ItemInvoiceVoucherController implements VoucherFormController {

    @FXML private ComboBox<Ledger> cmbPartyLedger;
    @FXML private Label lblAcctLedger;
    @FXML private ComboBox<Ledger> cmbAccountingLedger;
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

    @FXML private HBox dispatchBar;
    @FXML private TextField txtDispatchDoc;
    @FXML private TextField txtDestination;
    @FXML private TextField txtBuyerOrder;

    @FXML private Label colHdrGodown;
    @FXML private Label colHdrDiscount;
    @FXML private VBox itemRowsContainer;
    @FXML private VBox chargeRowsContainer;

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
    @FXML private Button btnAddItemRow;
    @FXML private Button btnAddChargeRow;
    @FXML private Button btnAutoRoundOff;

    private final List<ItemRowSlot> itemSlots = new ArrayList<>();
    private final List<ChargeRowSlot> chargeSlots = new ArrayList<>();
    private final java.util.Map<Long, SignedAmount> baseBalanceCache = new java.util.HashMap<>();
    private final java.util.Map<String, BigDecimal> baseStockCache = new java.util.HashMap<>();

    private VoucherShellContext shell;
    private String companyStateCode = "19";
    private List<Ledger> allLedgers = List.of();
    private List<Ledger> partyOptions = List.of();
    private List<Ledger> acctOptions = List.of();
    private List<Ledger> taxOptions = List.of();
    private List<StockItem> stockItems = List.of();
    private List<Godown> godowns = List.of();
    private List<UnitOfMeasure> units = List.of();

    private static final class ItemRowSlot {
        final VBox wrapper = new VBox(2);
        final HBox lineBox = new HBox(6);
        final Label lblIndex = new Label();
        final ComboBox<StockItem> cmbItem = new ComboBox<>();
        final TextField txtHsn = new TextField();
        final ComboBox<Godown> cmbGodown = new ComboBox<>();
        final TextField txtQty = new TextField();
        final ComboBox<UnitOfMeasure> cmbUnit = new ComboBox<>();
        final TextField txtRate = new TextField();
        final TextField txtDiscount = new TextField();
        final TextField txtGstRate = new TextField();
        final Label lblTaxable = new Label("0.00");
        final Label lblItemMeta = new Label();
        final Button btnDelete = new Button("×");
        boolean suppressEvents = false;
    }

    private static final class ChargeRowSlot {
        final HBox box = new HBox(8);
        final ComboBox<Ledger> cmbChargeLedger = new ComboBox<>();
        final TextField txtAmount = new TextField();
        final TextField txtGstRate = new TextField("0");
        final Button btnDelete = new Button("×");
    }

    @Override
    public VoucherTemplateMode getMode() {
        return VoucherTemplateMode.ITEM_INVOICE;
    }

    @Override
    public void initializeForm(VoucherShellContext shellContext) {
        this.shell = shellContext;
        this.companyStateCode = shellContext.appContext().getActiveSession()
                .map(s -> s.getProfile().stateCode())
                .orElse("19");

        VoucherParentType type = shell.strategy().voucherType();
        lblAcctLedger.setText(type == VoucherParentType.PURCHASE || type == VoucherParentType.DEBIT_NOTE
                ? "Purchase A/c:" : "Sales A/c:");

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
        cmbNoteReason.setValue(NoteReason.SALES_PURCHASE_RETURN);

        SearchableComboBoxSupport.install(cmbPartyLedger, l -> l == null ? "" : l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.install(cmbAccountingLedger, l -> l == null ? "" : l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.install(cmbCgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbSgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbIgstLedger, l -> l == null ? "" : l.name());
        SearchableComboBoxSupport.install(cmbRoundOffLedger, l -> l == null ? "" : l.name());

        TooltipHelper.bindDynamicValue(cmbPartyLedger, "Select Party / Cash / Bank Ledger (Alt+C to create)");
        TooltipHelper.bindDynamicValue(cmbAccountingLedger, "Select Sales / Purchase Ledger");
        TooltipHelper.bindDynamicValue(cmbCgstLedger, "Select CGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbSgstLedger, "Select SGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbIgstLedger, "Select IGST Duty Ledger");
        TooltipHelper.bindDynamicValue(cmbRoundOffLedger, "Select Round-Off Ledger");
        TooltipHelper.bindDynamicValue(cmbNoteReason, "Select Credit/Debit Note statutory reason");
        TooltipHelper.bindDynamicText(lblSupplyType);
        TooltipHelper.bindDynamicText(lblPartyBalanceHint);
        TooltipHelper.bindDynamicText(lblCreditLimitWarning);
        TooltipHelper.installOnTextField(txtPosStateCode, "2-digit GST Place of Supply State Code (e.g., 19 = West Bengal)");
        TooltipHelper.installOnTextField(txtSupplierInvNo, "Supplier Invoice / Bill Number (required for GSTR-2B ITC)");
        TooltipHelper.installOnTextField(txtOrigInvNo, "Original Sales/Purchase Invoice Number");
        TooltipHelper.installOnTextField(txtRoundOff, "Manual or Auto Round-Off adjustment");
        TooltipHelper.install(btnAddItemRow, "Append a new Stock Item / Service row");
        TooltipHelper.install(btnAddChargeRow, "Add an extra charge ledger (Freight, Packing, Insurance)");
        TooltipHelper.install(btnAutoRoundOff, "Automatically round invoice total to nearest ₹ 1.00");

        cmbPartyLedger.valueProperty().addListener((obs, o, party) -> onPartyChanged(party));
        cmbPartyLedger.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !cmbPartyLedger.isShowing()) {
                cmbAccountingLedger.requestFocus();
                event.consume();
            }
        });
        cmbAccountingLedger.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !cmbAccountingLedger.isShowing()) {
                if (isPurchase) txtSupplierInvNo.requestFocus();
                else if (isNote) txtOrigInvNo.requestFocus();
                else if (!itemSlots.isEmpty()) itemSlots.getFirst().cmbItem.requestFocus();
                event.consume();
            }
        });

        txtPosStateCode.setText(companyStateCode);
        txtPosStateCode.textProperty().addListener((obs, o, n) -> recalculateAll());
        txtRoundOff.textProperty().addListener((obs, o, n) -> recalculateAll());

        refreshMasters();
        applyF12Config(shell.configSupplier().get());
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
        CompanyFeatures f = activeFeatures();
        boolean showGodown = config.showGodownColumn() && f.enableMultipleGodowns();
        boolean showDisc = config.showDiscountColumn() && f.enableSeparateDiscountCol();
        boolean showDispatch = config.showBuyerDispatchDetails() && shell.strategy().voucherType() == VoucherParentType.SALES;
        boolean gstOn = f.enableGst();

        colHdrGodown.setVisible(showGodown);
        colHdrGodown.setManaged(showGodown);
        colHdrDiscount.setVisible(showDisc);
        colHdrDiscount.setManaged(showDisc);
        dispatchBar.setVisible(showDispatch);
        dispatchBar.setManaged(showDispatch);

        txtPosStateCode.setDisable(!gstOn);
        lblSupplyType.setVisible(gstOn);
        lblSupplyType.setManaged(gstOn);
        cmbCgstLedger.setDisable(!gstOn);
        cmbSgstLedger.setDisable(!gstOn);
        cmbIgstLedger.setDisable(!gstOn);

        for (ItemRowSlot row : itemSlots) {
            row.cmbGodown.setVisible(showGodown);
            row.cmbGodown.setManaged(showGodown);
            row.txtDiscount.setVisible(showDisc);
            row.txtDiscount.setManaged(showDisc);
            row.txtHsn.setDisable(!gstOn);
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
        baseStockCache.clear();
        shell.appContext().createAccountMasterService().ifPresent(acct -> {
            this.allLedgers = acct.listActiveLedgers();
            this.partyOptions = shell.strategy().filterHeaderLedgers(allLedgers);
            this.acctOptions = VoucherTypeRuleRegistry.filterAndPrioritize(
                    allLedgers, java.util.Set.of(), shell.strategy().prioritizedDetailGroups());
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

            Ledger prevAcct = cmbAccountingLedger.getValue();
            SearchableComboBoxSupport.setItems(cmbAccountingLedger, acctOptions);
            if (prevAcct != null) {
                acctOptions.stream().filter(l -> l.id() == prevAcct.id()).findFirst().ifPresent(cmbAccountingLedger::setValue);
            } else if (!acctOptions.isEmpty()) {
                cmbAccountingLedger.getSelectionModel().selectFirst();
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
        });

        shell.appContext().createInventoryMasterService().ifPresent(inv -> {
            this.stockItems = inv.listActiveItems();
            this.godowns = inv.listGodowns();
            this.units = inv.listUnits();

            for (ItemRowSlot row : itemSlots) {
                StockItem prevItem = row.cmbItem.getValue();
                SearchableComboBoxSupport.setItems(row.cmbItem, stockItems);
                if (prevItem != null) {
                    stockItems.stream().filter(i -> i.id() == prevItem.id()).findFirst().ifPresent(row.cmbItem::setValue);
                }
                Godown prevGodown = row.cmbGodown.getValue();
                SearchableComboBoxSupport.setItems(row.cmbGodown, godowns);
                if (prevGodown != null) {
                    godowns.stream().filter(g -> g.id() == prevGodown.id()).findFirst().ifPresent(row.cmbGodown::setValue);
                } else if (!godowns.isEmpty()) {
                    row.cmbGodown.getSelectionModel().selectFirst();
                }
                UnitOfMeasure prevUnit = row.cmbUnit.getValue();
                SearchableComboBoxSupport.setItems(row.cmbUnit, units);
                if (prevUnit != null) {
                    units.stream().filter(u -> u.id() == prevUnit.id()).findFirst().ifPresent(row.cmbUnit::setValue);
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
        if (!itemSlots.isEmpty()) {
            Platform.runLater(() -> itemSlots.getLast().txtRate.requestFocus());
        } else {
            focusFirstField();
        }
    }

    @Override
    public void resetForm() {
        baseBalanceCache.clear();
        baseStockCache.clear();
        txtSupplierInvNo.clear();
        dpSupplierInvDate.setValue(null);
        txtOrigInvNo.clear();
        dpOrigInvDate.setValue(null);
        cmbNoteReason.setValue(NoteReason.SALES_PURCHASE_RETURN);
        txtDispatchDoc.clear();
        txtDestination.clear();
        txtBuyerOrder.clear();
        txtRoundOff.clear();

        itemRowsContainer.getChildren().clear();
        itemSlots.clear();
        chargeRowsContainer.getChildren().clear();
        chargeSlots.clear();

        appendItemRow(null, null, null, null, null, null, null, null);
        recalculateAll();
    }

    @Override
    public VoucherTotalsSummary computeTotals() {
        List<VoucherItemLine> lines = buildCompiledItemLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());
        boolean valid = MoneyUtils.isPositive(summary.grandTotal());
        return new VoucherTotalsSummary(
                summary.grandTotal(),
                summary.grandTotal(),
                "Taxable: ₹ " + IndianCurrencyFormatter.format(summary.totalTaxable()),
                "Tax: ₹ " + IndianCurrencyFormatter.format(
                        MoneyUtils.add(summary.totalCgst(), MoneyUtils.add(summary.totalSgst(), summary.totalIgst()))),
                valid ? "Invoice Total: ₹ " + IndianCurrencyFormatter.format(summary.grandTotal()) : "Add Item Lines",
                "Items: " + lines.stream().filter(l -> l.lineKind() == LineKind.ITEM).count(),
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
        Ledger acctLedger = SearchableComboBoxSupport.requireValidSelection(cmbAccountingLedger)
                .orElseThrow(() -> {
                    cmbAccountingLedger.requestFocus();
                    return new AccountingValidationException("Select a Sales / Purchase Account.");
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

        List<VoucherItemLine> compiledLines = buildCompiledItemLines(false);
        if (compiledLines.stream().noneMatch(l -> l.lineKind() == LineKind.ITEM)) {
            throw new AccountingValidationException("Add at least one Stock Item line.");
        }

        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                compiledLines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());

        CompanyFeatures f = activeFeatures();
        if (f.enableCreditLimitChecks() && type == VoucherParentType.SALES && MoneyUtils.isPositive(party.creditLimit())) {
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
        if (f.blockNegativeStock() && (type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE)) {
            for (VoucherItemLine line : compiledLines) {
                if (line.lineKind() == LineKind.ITEM && line.stockItemId() != null) {
                    StockItem si = stockItems.stream().filter(s -> s.id() == line.stockItemId()).findFirst().orElse(null);
                    if (si != null && !si.isService()) {
                        BigDecimal avail = VoucherBalancePreviewHelper.getBaseAvailableStock(
                                shell, baseStockCache, si, line.godownId());
                        BigDecimal req = MoneyUtils.isPositive(line.baseQty()) ? line.baseQty() : line.quantity();
                        if (avail.compareTo(req) < 0) {
                            throw new AccountingValidationException(
                                    "Negative Stock blocked for '" + si.name() + "': Available "
                                            + UnitConversionService.formatDualUnitQty(avail, si)
                                            + ", Required " + UnitConversionService.formatDualUnitQty(req, si) + ".");
                        }
                    }
                }
            }
        }

        List<VoucherEntry> entries = InvoicePostingHelper.compileInvoiceEntries(
                type, party, acctLedger, compiledLines, summary,
                cmbCgstLedger.getValue(), cmbSgstLedger.getValue(), cmbIgstLedger.getValue(), cmbRoundOffLedger.getValue()
        );
        java.util.Set<Long> serviceIds = stockItems.stream()
                .filter(StockItem::isService)
                .map(StockItem::id)
                .collect(java.util.stream.Collectors.toSet());
        List<VoucherInventoryEntry> movements = InventoryMovementMapper.fromInvoiceItemLines(
                type, compiledLines, serviceIds);

        return new VoucherDraftData(
                party.id(), party.name(), txtPosStateCode.getText(),
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? trimOrNull(txtOrigInvNo.getText()) : null,
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? dpOrigInvDate.getValue() : null,
                type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE ? noteReasonStr : null,
                null,
                buildDispatchJson(),
                type == VoucherParentType.PURCHASE ? trimOrNull(txtSupplierInvNo.getText()) : null,
                type == VoucherParentType.PURCHASE ? dpSupplierInvDate.getValue() : null,
                entries, movements, compiledLines, List.of(), List.of()
        );
    }

    @Override
    public void hydrateFromVoucher(Voucher voucher) {
        baseBalanceCache.clear();
        baseStockCache.clear();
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

        itemRowsContainer.getChildren().clear();
        itemSlots.clear();
        chargeRowsContainer.getChildren().clear();
        chargeSlots.clear();

        if (!voucher.itemLines().isEmpty()) {
            for (VoucherItemLine il : voucher.itemLines()) {
                if (il.lineKind() == LineKind.ITEM && il.stockItemId() != null) {
                    StockItem item = stockItems.stream().filter(s -> s.id() == il.stockItemId()).findFirst().orElse(null);
                    Godown g = il.godownId() == null ? null
                            : godowns.stream().filter(gd -> gd.id() == il.godownId()).findFirst().orElse(null);
                    UnitOfMeasure u = il.billedUnitId() != null
                            ? units.stream().filter(un -> un.id() == il.billedUnitId()).findFirst().orElse(null)
                            : (il.unitSymbol() == null ? null
                            : units.stream().filter(un -> un.symbol().equalsIgnoreCase(il.unitSymbol())).findFirst().orElse(null));
                    BigDecimal displayQty = MoneyUtils.isPositive(il.billedQty()) ? il.billedQty() : il.quantity();
                    appendItemRow(item, g, il.hsnSacCode(), displayQty, u, il.rate(), il.discountPercent(), il.gstRate());
                    if (il.ledgerId() != null) {
                        acctOptions.stream().filter(l -> l.id() == il.ledgerId()).findFirst().ifPresent(cmbAccountingLedger::setValue);
                    }
                } else if (il.lineKind() == LineKind.CHARGE && il.ledgerId() != null) {
                    Ledger chargeL = allLedgers.stream().filter(l -> l.id() == il.ledgerId()).findFirst().orElse(null);
                    appendChargeRow(chargeL, il.taxableAmount(), il.gstRate());
                }
            }
        } else if (!voucher.inventoryEntries().isEmpty()) {
            for (VoucherInventoryEntry inv : voucher.inventoryEntries()) {
                StockItem item = stockItems.stream().filter(s -> s.id() == inv.stockItemId()).findFirst().orElse(null);
                Godown g = inv.godownId() == null ? null
                        : godowns.stream().filter(gd -> gd.id() == inv.godownId()).findFirst().orElse(null);
                appendItemRow(item, g, inv.hsnSacCode(), inv.quantity(), null, inv.rate(), inv.discountPercent(), inv.gstRate());
            }
        }

        if (itemSlots.isEmpty()) {
            appendItemRow(null, null, null, null, null, null, null, null);
        }
        hydrateTaxAndDispatchFromVoucher(voucher);
        recalculateAll();
    }

    private void hydrateTaxAndDispatchFromVoucher(Voucher voucher) {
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
        if (voucher.dispatchDetails() != null && !voucher.dispatchDetails().isBlank()) {
            txtDispatchDoc.setText(extractJsonField(voucher.dispatchDetails(), "doc"));
            txtDestination.setText(extractJsonField(voucher.dispatchDetails(), "dest"));
            txtBuyerOrder.setText(extractJsonField(voucher.dispatchDetails(), "order"));
        }
    }

    private static String extractJsonField(String json, String key) {
        String marker = "\"" + key + "\":\"";
        int start = json.indexOf(marker);
        if (start < 0) return "";
        int valStart = start + marker.length();
        int end = json.indexOf('"', valStart);
        return end > valStart ? json.substring(valStart, end).replace("\\\"", "\"") : "";
    }

    @Override
    public VoucherTransferState extractTransferState() {
        List<VoucherItemLine> lines = buildCompiledItemLines(true);
        List<VoucherEntry> entries = List.of();
        try {
            if (cmbPartyLedger.getValue() != null && cmbAccountingLedger.getValue() != null
                    && !lines.isEmpty()) {
                InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                        lines, parseDecimal(txtRoundOff.getText()), companyStateCode, txtPosStateCode.getText());
                if (MoneyUtils.isPositive(summary.grandTotal())) {
                    entries = InvoicePostingHelper.compileInvoiceEntries(
                            shell.strategy().voucherType(),
                            cmbPartyLedger.getValue(),
                            cmbAccountingLedger.getValue(),
                            lines, summary,
                            cmbCgstLedger.getValue(), cmbSgstLedger.getValue(),
                            cmbIgstLedger.getValue(), cmbRoundOffLedger.getValue()
                    );
                }
            }
        } catch (Exception ignored) {
            // Lenient on mode switch
        }
        return new VoucherTransferState(
                cmbPartyLedger.getValue(),
                txtPosStateCode.getText(),
                txtOrigInvNo.getText(),
                dpOrigInvDate.getValue(),
                cmbNoteReason.getValue() != null ? cmbNoteReason.getValue().getDisplayName() : null,
                null,
                buildDispatchJson(),
                entries, lines, List.of(), List.of()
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

    @Override
    public boolean handleAltCAction(Node focusOwner) {
        for (ItemRowSlot row : itemSlots) {
            if (isOwnedBy(focusOwner, row.cmbItem)) {
                QuickInventoryMasterModal.showCreateStockItem(shell.appContext(), shell.windowSupplier().get(), row.cmbItem)
                        .ifPresent(created -> {
                            refreshMasters();
                            stockItems.stream().filter(i -> i.id() == created.id()).findFirst()
                                    .ifPresent(row.cmbItem::setValue);
                        });
                return true;
            }
            if (isOwnedBy(focusOwner, row.cmbGodown)) {
                QuickInventoryMasterModal.showCreateGodown(shell.appContext(), shell.windowSupplier().get(), row.cmbGodown)
                        .ifPresent(created -> {
                            refreshMasters();
                            godowns.stream().filter(g -> g.id() == created.id()).findFirst()
                                    .ifPresent(row.cmbGodown::setValue);
                        });
                return true;
            }
            if (isOwnedBy(focusOwner, row.cmbUnit)) {
                QuickInventoryMasterModal.showCreateUnit(shell.appContext(), shell.windowSupplier().get(), row.cmbUnit)
                        .ifPresent(created -> {
                            refreshMasters();
                            units.stream().filter(u -> u.id() == created.id()).findFirst()
                                    .ifPresent(row.cmbUnit::setValue);
                        });
                return true;
            }
        }
        return false;
    }

    @Override
    public void notifyMasterCreated(Ledger ledger) {
        refreshMasters();
        if (ledger == null) return;
        partyOptions.stream().filter(l -> l.id() == ledger.id()).findFirst().ifPresent(l -> {
            if (cmbPartyLedger.isFocused() || cmbPartyLedger.getEditor().isFocused()) {
                cmbPartyLedger.setValue(l);
            }
        });
    }

    @FXML
    private void onAddItemRowClick() {
        ItemRowSlot slot = appendItemRow(null, null, null, null, null, null, null, null);
        Platform.runLater(() -> slot.cmbItem.requestFocus());
    }

    @FXML
    private void onAddChargeRowClick() {
        appendChargeRow(null, null, BigDecimal.ZERO);
    }

    @FXML
    private void onAutoRoundOffClick() {
        List<VoucherItemLine> lines = buildCompiledItemLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, MoneyUtils.ZERO, companyStateCode, txtPosStateCode.getText());
        BigDecimal rounded = summary.grandTotal().setScale(0, RoundingMode.HALF_UP);
        BigDecimal diff = MoneyUtils.subtract(rounded, summary.grandTotal());
        txtRoundOff.setText(MoneyUtils.scaleDisplay(diff).toPlainString());
        recalculateAll();
    }

    private ItemRowSlot appendItemRow(
            StockItem item, Godown godown, String hsn, BigDecimal qty,
            UnitOfMeasure unit, BigDecimal rate, BigDecimal discPct, BigDecimal gstPct
    ) {
        ItemRowSlot row = new ItemRowSlot();
        row.wrapper.getStyleClass().add("voucher-grid-row");
        row.lineBox.setAlignment(Pos.CENTER_LEFT);

        row.lblIndex.setPrefWidth(24);
        row.lblIndex.setMinWidth(24);
        row.lblIndex.getStyleClass().add("secondary-text");

        HBox.setHgrow(row.cmbItem, Priority.ALWAYS);
        row.cmbItem.setMaxWidth(Double.MAX_VALUE);
        row.cmbItem.setPromptText("Stock Item (Alt+C)...");
        SearchableComboBoxSupport.install(row.cmbItem, i -> {
            if (i == null) return "";
            String sku = i.skuBarcode() != null && !i.skuBarcode().isBlank() ? " [" + i.skuBarcode() + "]" : "";
            String stockBadge = i.isService()
                    ? " [Service]"
                    : " [Avail: " + UnitConversionService.formatDualUnitQty(i.currentQty(), i) + "]";
            return i.name() + sku + stockBadge;
        });
        SearchableComboBoxSupport.setItems(row.cmbItem, stockItems);
        if (item != null) row.cmbItem.setValue(item);
        TooltipHelper.bindDynamicValue(row.cmbItem, "Select Stock Item or Service (Alt+C to create)");

        row.txtHsn.setPrefWidth(76);
        row.txtHsn.setMinWidth(76);
        row.txtHsn.setPromptText("HSN");
        if (hsn != null) row.txtHsn.setText(hsn);

        row.cmbGodown.setPrefWidth(128);
        row.cmbGodown.setMinWidth(128);
        SearchableComboBoxSupport.install(row.cmbGodown, g -> g == null ? "" : g.name());
        SearchableComboBoxSupport.setItems(row.cmbGodown, godowns);
        if (godown != null) row.cmbGodown.setValue(godown);
        else if (!godowns.isEmpty()) row.cmbGodown.getSelectionModel().selectFirst();
        TooltipHelper.bindDynamicValue(row.cmbGodown, "Select Godown / Warehouse");
        boolean showGodown = shell.configSupplier().get().showGodownColumn();
        row.cmbGodown.setVisible(showGodown);
        row.cmbGodown.setManaged(showGodown);

        row.txtQty.setPrefWidth(70);
        row.txtQty.setMinWidth(70);
        row.txtQty.setAlignment(Pos.CENTER_RIGHT);
        row.txtQty.setPromptText("Qty");
        if (qty != null && MoneyUtils.isPositive(qty)) row.txtQty.setText(MoneyUtils.scaleDisplay(qty).toPlainString());

        row.cmbUnit.setPrefWidth(78);
        row.cmbUnit.setMinWidth(78);
        SearchableComboBoxSupport.install(row.cmbUnit, u -> u == null ? "" : u.symbol());
        TooltipHelper.bindDynamicValue(row.cmbUnit, "Unit");
        List<UnitOfMeasure> allowed = item != null ? UnitConversionService.allowedUnitsForItem(item, units) : units;
        SearchableComboBoxSupport.setItems(row.cmbUnit, allowed.isEmpty() ? units : allowed);
        if (unit != null) row.cmbUnit.setValue(unit);
        else if (item != null) units.stream().filter(u -> u.id() == item.unitId()).findFirst().ifPresent(row.cmbUnit::setValue);

        row.txtRate.setPrefWidth(86);
        row.txtRate.setMinWidth(86);
        row.txtRate.setAlignment(Pos.CENTER_RIGHT);
        row.txtRate.setPromptText("Rate");
        if (rate != null && MoneyUtils.isPositive(rate)) row.txtRate.setText(MoneyUtils.scaleDisplay(rate).toPlainString());

        row.txtDiscount.setPrefWidth(56);
        row.txtDiscount.setMinWidth(56);
        row.txtDiscount.setAlignment(Pos.CENTER_RIGHT);
        row.txtDiscount.setPromptText("0");
        if (discPct != null) row.txtDiscount.setText(MoneyUtils.scaleDisplay(discPct).toPlainString());
        boolean showDisc = shell.configSupplier().get().showDiscountColumn();
        row.txtDiscount.setVisible(showDisc);
        row.txtDiscount.setManaged(showDisc);

        row.txtGstRate.setPrefWidth(64);
        row.txtGstRate.setMinWidth(64);
        row.txtGstRate.setAlignment(Pos.CENTER_RIGHT);
        row.txtGstRate.setPromptText("GST%");
        if (gstPct != null) row.txtGstRate.setText(MoneyUtils.scaleDisplay(gstPct).toPlainString());

        row.lblTaxable.setPrefWidth(98);
        row.lblTaxable.setMinWidth(98);
        row.lblTaxable.setAlignment(Pos.CENTER_RIGHT);
        row.lblTaxable.getStyleClass().add("money-cell");

        row.btnDelete.getStyleClass().add("top-icon-btn");
        row.btnDelete.setPrefWidth(26);
        row.btnDelete.setMinWidth(26);
        row.btnDelete.setFocusTraversable(false);
        row.btnDelete.setOnAction(e -> removeItemRow(row));

        row.lblItemMeta.getStyleClass().add("balance-hint-label");
        row.lblItemMeta.setStyle("-fx-padding: 0 0 0 30;");

        row.lineBox.getChildren().addAll(
                row.lblIndex, row.cmbItem, row.txtHsn, row.cmbGodown,
                row.txtQty, row.cmbUnit, row.txtRate, row.txtDiscount,
                row.txtGstRate, row.lblTaxable, row.btnDelete
        );
        row.wrapper.getChildren().addAll(row.lineBox, row.lblItemMeta);

        wireItemRowEvents(row);
        itemSlots.add(row);
        itemRowsContainer.getChildren().add(row.wrapper);
        renumberItemRows();
        return row;
    }

    private void wireItemRowEvents(ItemRowSlot row) {
        row.cmbItem.valueProperty().addListener((obs, oldItem, newItem) -> {
            if (row.suppressEvents || newItem == null) return;
            row.suppressEvents = true;
            try {
                row.txtHsn.setText(newItem.hsnSacCode() == null ? "" : newItem.hsnSacCode());
                row.txtGstRate.setText(MoneyUtils.scaleDisplay(newItem.gstRate()).toPlainString());
                List<UnitOfMeasure> allowed = UnitConversionService.allowedUnitsForItem(newItem, units);
                SearchableComboBoxSupport.setItems(row.cmbUnit, allowed.isEmpty() ? units : allowed);
                units.stream().filter(u -> u.id() == newItem.unitId()).findFirst().ifPresent(row.cmbUnit::setValue);
                if (newItem.defaultGodownId() != null) {
                    godowns.stream().filter(g -> g.id() == newItem.defaultGodownId()).findFirst().ifPresent(row.cmbGodown::setValue);
                }

                BigDecimal stdRate = resolveStandardRate(newItem);
                if (row.txtRate.getText() == null || row.txtRate.getText().isBlank() || oldItem != null) {
                    BigDecimal suggestedRate = MoneyUtils.isPositive(stdRate)
                            ? stdRate
                            : shell.appContext().createVoucherQueryRepository()
                                    .flatMap(q -> q.findLastItemRate(newItem.id(), shell.strategy().voucherType()))
                                    .filter(MoneyUtils::isPositive)
                                    .orElse(newItem.openingRate());
                    if (MoneyUtils.isPositive(suggestedRate)) {
                        row.txtRate.setText(MoneyUtils.scaleDisplay(suggestedRate).toPlainString());
                    }
                }
                if (newItem.isService()) {
                    row.cmbItem.setTooltip(new Tooltip("Service Item (Non-Inventory, SAC: "
                            + (newItem.hsnSacCode() == null ? "-" : newItem.hsnSacCode()) + ")"));
                } else {
                    BigDecimal baseAvail = VoucherBalancePreviewHelper.getBaseAvailableStock(
                            shell, baseStockCache, newItem, null);
                    row.cmbItem.setTooltip(new Tooltip("Available Stock: "
                            + UnitConversionService.formatDualUnitQty(baseAvail, newItem)));
                }
            } finally {
                row.suppressEvents = false;
            }
            recalculateAll();
        });

        row.cmbUnit.valueProperty().addListener((obs, oldU, newU) -> {
            if (row.suppressEvents || newU == null) return;
            StockItem item = row.cmbItem.getValue();
            if (item != null && oldU != null && oldU.id() != newU.id()) {
                BigDecimal stdBaseRate = resolveStandardRate(item);
                BigDecimal oldStdForUnit = UnitConversionService.convertRateForUnit(stdBaseRate, oldU.id(), item);
                BigDecimal currentEntered = parseDecimal(row.txtRate.getText());
                if (MoneyUtils.isPositive(stdBaseRate)
                        && (MoneyUtils.isZero(currentEntered) || MoneyUtils.equalsMonetary(currentEntered, oldStdForUnit))) {
                    BigDecimal converted = UnitConversionService.convertRateForUnit(stdBaseRate, newU.id(), item);
                    row.suppressEvents = true;
                    try {
                        row.txtRate.setText(MoneyUtils.scaleDisplay(converted).toPlainString());
                    } finally {
                        row.suppressEvents = false;
                    }
                }
            }
            recalculateAll();
        });

        row.cmbItem.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !row.cmbItem.isShowing()) {
                int idx = itemSlots.indexOf(row);
                String text = row.cmbItem.getEditor().getText();
                if ((text == null || text.isBlank()) && idx > 0 && itemSlots.stream().anyMatch(s -> s.cmbItem.getValue() != null)) {
                    itemSlots.remove(row);
                    itemRowsContainer.getChildren().remove(row.wrapper);
                    renumberItemRows();
                    shell.focusNarrationAction().run();
                } else {
                    row.txtQty.requestFocus();
                    Platform.runLater(() -> row.txtQty.selectAll());
                }
                event.consume();
            }
        });

        row.txtQty.textProperty().addListener((o, ov, nv) -> recalculateAll());
        row.txtRate.textProperty().addListener((o, ov, nv) -> recalculateAll());
        row.txtDiscount.textProperty().addListener((o, ov, nv) -> recalculateAll());
        row.txtGstRate.textProperty().addListener((o, ov, nv) -> recalculateAll());

        row.txtQty.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                row.txtRate.requestFocus();
                Platform.runLater(() -> row.txtRate.selectAll());
                event.consume();
            }
        });
        row.txtRate.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                if (row.txtDiscount.isVisible()) {
                    row.txtDiscount.requestFocus();
                } else {
                    advanceAfterItemRow(row);
                }
                event.consume();
            }
        });
        row.txtDiscount.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                advanceAfterItemRow(row);
                event.consume();
            }
        });
    }

    private void advanceAfterItemRow(ItemRowSlot row) {
        int idx = itemSlots.indexOf(row);
        if (idx + 1 < itemSlots.size()) {
            itemSlots.get(idx + 1).cmbItem.requestFocus();
        } else {
            ItemRowSlot next = appendItemRow(null, null, null, null, null, null, null, null);
            Platform.runLater(() -> next.cmbItem.requestFocus());
        }
    }

    private void appendChargeRow(Ledger chargeLedger, BigDecimal amount, BigDecimal gstPct) {
        ChargeRowSlot slot = new ChargeRowSlot();
        slot.box.setAlignment(Pos.CENTER_LEFT);
        SearchableComboBoxSupport.install(slot.cmbChargeLedger, l -> l == null ? "" : l.name() + " (" + l.groupName() + ")");
        SearchableComboBoxSupport.setItems(slot.cmbChargeLedger, allLedgers);
        HBox.setHgrow(slot.cmbChargeLedger, Priority.ALWAYS);
        slot.cmbChargeLedger.setMaxWidth(Double.MAX_VALUE);
        slot.cmbChargeLedger.setPromptText("Additional Charge Ledger (Freight / Packing)...");
        if (chargeLedger != null) slot.cmbChargeLedger.setValue(chargeLedger);

        slot.txtAmount.setPrefWidth(100);
        slot.txtAmount.setAlignment(Pos.CENTER_RIGHT);
        slot.txtAmount.setPromptText("Amount");
        if (amount != null && MoneyUtils.isPositive(amount)) slot.txtAmount.setText(MoneyUtils.scaleDisplay(amount).toPlainString());

        slot.txtGstRate.setPrefWidth(55);
        slot.txtGstRate.setAlignment(Pos.CENTER_RIGHT);
        slot.txtGstRate.setPromptText("GST%");
        if (gstPct != null) slot.txtGstRate.setText(MoneyUtils.scaleDisplay(gstPct).toPlainString());

        slot.btnDelete.getStyleClass().add("top-icon-btn");
        slot.btnDelete.setOnAction(e -> {
            chargeSlots.remove(slot);
            chargeRowsContainer.getChildren().remove(slot.box);
            recalculateAll();
        });

        slot.txtAmount.textProperty().addListener((o, ov, nv) -> recalculateAll());
        slot.txtGstRate.textProperty().addListener((o, ov, nv) -> recalculateAll());

        slot.box.getChildren().addAll(slot.cmbChargeLedger, slot.txtAmount, slot.txtGstRate, slot.btnDelete);
        chargeSlots.add(slot);
        chargeRowsContainer.getChildren().add(slot.box);
    }

    private void removeItemRow(ItemRowSlot row) {
        if (itemSlots.size() <= 1) {
            row.cmbItem.setValue(null);
            row.cmbItem.getEditor().clear();
            row.txtHsn.clear();
            row.txtQty.clear();
            row.txtRate.clear();
            row.txtDiscount.clear();
            row.txtGstRate.clear();
            row.lblTaxable.setText("0.00");
            row.lblItemMeta.setText("");
            recalculateAll();
            return;
        }
        itemSlots.remove(row);
        itemRowsContainer.getChildren().remove(row.wrapper);
        renumberItemRows();
        recalculateAll();
    }

    private void renumberItemRows() {
        for (int i = 0; i < itemSlots.size(); i++) {
            itemSlots.get(i).lblIndex.setText(String.valueOf(i + 1));
        }
    }

    private void onPartyChanged(Ledger party) {
        if (party != null) {
            String resolvedPos = GstTaxCalculator.resolvePlaceOfSupplyStateCode(
                    companyStateCode, party.gstin(), party.stateCode(), null);
            if (!resolvedPos.isBlank()) {
                txtPosStateCode.setText(resolvedPos);
            }
        }
        recalculateAll();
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

        List<VoucherItemLine> lines = buildCompiledItemLines(true);
        InvoiceTaxSummary summary = GstTaxCalculator.calculateInvoiceSummary(
                lines, parseDecimal(txtRoundOff.getText()), companyStateCode, pos);

        lblTaxableSummary.setText("Taxable: ₹ " + IndianCurrencyFormatter.format(summary.totalTaxable())
                + (MoneyUtils.isPositive(summary.additionalChargesTotal())
                ? " + Charges: ₹ " + IndianCurrencyFormatter.format(summary.additionalChargesTotal()) : ""));
        lblTaxBreakdown.setText(intra
                ? "CGST: ₹ " + IndianCurrencyFormatter.format(summary.totalCgst())
                + "  |  SGST: ₹ " + IndianCurrencyFormatter.format(summary.totalSgst())
                : "IGST: ₹ " + IndianCurrencyFormatter.format(summary.totalIgst()));
        lblGrandTotal.setText("Invoice Total: ₹ " + IndianCurrencyFormatter.format(summary.grandTotal()));

        updatePartyBalanceAndCreditWarning(summary.grandTotal());
        if (shell != null) {
            shell.notifyTotalsChanged().run();
        }
    }

    private void updatePartyBalanceAndCreditWarning(BigDecimal grandTotal) {
        Ledger party = cmbPartyLedger.getValue();
        if (party == null) {
            lblPartyBalanceHint.setText("Select Party to view live balance & credit limit");
            lblCreditLimitWarning.setText("");
            return;
        }
        VoucherParentType type = shell.strategy().voucherType();
        DrCr side = (type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE) ? DrCr.DR : DrCr.CR;
        List<DraftLedgerLine> draftLines = MoneyUtils.isPositive(grandTotal)
                ? List.of(new DraftLedgerLine(party.id(), side, grandTotal))
                : List.of();
        LedgerProjection proj = VoucherBalancePreviewHelper.computeProjection(
                shell, baseBalanceCache, party, draftLines);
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

    private List<VoucherItemLine> buildCompiledItemLines(boolean lenient) {
        List<VoucherItemLine> lines = new ArrayList<>();
        VoucherParentType type = shell.strategy().voucherType();
        boolean isOutward = type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE;
        Ledger acctLedger = cmbAccountingLedger.getValue();
        String pos = txtPosStateCode.getText();
        int lineNo = 1;

        java.util.Map<Long, BigDecimal> totalDraftBaseQtyByItem = new java.util.HashMap<>();
        for (ItemRowSlot row : itemSlots) {
            StockItem item = row.cmbItem.getValue();
            BigDecimal qty = parseDecimal(row.txtQty.getText());
            if (item != null && !item.isService() && MoneyUtils.isPositive(qty)) {
                UnitOfMeasure u = row.cmbUnit.getValue();
                Long uId = u != null ? u.id() : item.unitId();
                BigDecimal baseQty = UnitConversionService.toBaseQty(qty, uId, item);
                totalDraftBaseQtyByItem.merge(item.id(), baseQty, MoneyUtils::add);
            }
        }

        for (ItemRowSlot row : itemSlots) {
            StockItem item = row.cmbItem.getValue();
            BigDecimal qty = parseDecimal(row.txtQty.getText());
            BigDecimal rate = parseDecimal(row.txtRate.getText());
            BigDecimal disc = row.txtDiscount.isVisible() ? parseDecimal(row.txtDiscount.getText()) : MoneyUtils.ZERO;
            BigDecimal gstRate = parseDecimal(row.txtGstRate.getText());

            if (item == null) {
                row.lblTaxable.setText("0.00");
                row.lblItemMeta.setText("");
                if (!lenient && (MoneyUtils.isPositive(qty) || MoneyUtils.isPositive(rate))) {
                    throw new AccountingValidationException("Select a valid Stock Item on row " + row.lblIndex.getText());
                }
                continue;
            }
            UnitOfMeasure u = row.cmbUnit.getValue();
            Long billedUnitId = u != null ? u.id() : item.unitId();
            BigDecimal rowBaseQty = item.isService()
                    ? qty
                    : UnitConversionService.toBaseQty(qty, billedUnitId, item);

            BigDecimal baseAvail = item.isService()
                    ? MoneyUtils.ZERO
                    : VoucherBalancePreviewHelper.getBaseAvailableStock(shell, baseStockCache, item, null);
            BigDecimal totalBaseQtyForItem = totalDraftBaseQtyByItem.getOrDefault(item.id(), MoneyUtils.ZERO);
            StockProjection stockCheck = item.isService()
                    ? new StockProjection(MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, false)
                    : (isOutward
                            ? BalanceProjectionEngine.projectStock(baseAvail, totalBaseQtyForItem, MoneyUtils.ZERO)
                            : BalanceProjectionEngine.projectStock(baseAvail, MoneyUtils.ZERO, totalBaseQtyForItem));

            if (!MoneyUtils.isPositive(qty) || !MoneyUtils.isPositive(rate)) {
                row.lblTaxable.setText("0.00");
                row.lblItemMeta.setText(item.isService()
                        ? "Service (Non-Inventory)"
                        : "Avail: " + UnitConversionService.formatDualUnitQty(stockCheck.baseAvailableQty(), item));
                if (!lenient) {
                    throw new AccountingValidationException("Enter positive Qty and Rate for '" + item.name() + "'.");
                }
                continue;
            }

            LineTaxResult res = GstTaxCalculator.calculateLine(qty, rate, disc, gstRate, companyStateCode, pos);
            BigDecimal cessAmt = MoneyUtils.percentage(res.taxableValue(), item.cessRate());
            BigDecimal rowTotalWithCess = MoneyUtils.add(res.totalAmount(), cessAmt);
            row.lblTaxable.setText(IndianCurrencyFormatter.format(res.taxableValue()));

            String taxNote = res.intraState()
                    ? "CGST ₹ " + IndianCurrencyFormatter.format(res.cgstAmount()) + " + SGST ₹ " + IndianCurrencyFormatter.format(res.sgstAmount())
                    : "IGST ₹ " + IndianCurrencyFormatter.format(res.igstAmount());
            if (MoneyUtils.isPositive(cessAmt)) {
                taxNote += " + Cess ₹ " + IndianCurrencyFormatter.format(cessAmt);
            }
            if (item.isService()) {
                row.lblItemMeta.setText("Service (Non-Inventory) | " + taxNote);
                row.lblItemMeta.getStyleClass().remove("negative-text");
                if (!row.lblItemMeta.getStyleClass().contains("balance-hint-label")) {
                    row.lblItemMeta.getStyleClass().add("balance-hint-label");
                }
            } else if (isOutward && stockCheck.negativeStock()) {
                row.lblItemMeta.setText("⚠ Negative Stock (" + UnitConversionService.formatDualUnitQty(stockCheck.projectedQty(), item)
                        + ") | " + taxNote);
                row.lblItemMeta.getStyleClass().remove("balance-hint-label");
                if (!row.lblItemMeta.getStyleClass().contains("negative-text")) {
                    row.lblItemMeta.getStyleClass().add("negative-text");
                }
            } else {
                row.lblItemMeta.setText("Avail: " + UnitConversionService.formatDualUnitQty(stockCheck.baseAvailableQty(), item)
                        + " | " + taxNote);
                row.lblItemMeta.getStyleClass().remove("negative-text");
                if (!row.lblItemMeta.getStyleClass().contains("balance-hint-label")) {
                    row.lblItemMeta.getStyleClass().add("balance-hint-label");
                }
            }

            Godown g = row.cmbGodown.isVisible() ? row.cmbGodown.getValue() : null;
            lines.add(new VoucherItemLine(
                    0L, lineNo++, LineKind.ITEM,
                    item.id(), item.name(),
                    acctLedger != null ? acctLedger.id() : null,
                    acctLedger != null ? acctLedger.name() : null,
                    g != null ? g.id() : null,
                    g != null ? g.name() : null,
                    row.txtHsn.getText(),
                    qty, u != null ? u.symbol() : item.unitSymbol(),
                    rate, disc, res.taxableValue(), gstRate,
                    res.cgstAmount(), res.sgstAmount(), res.igstAmount(),
                    cessAmt, rowTotalWithCess,
                    billedUnitId, qty, rowBaseQty
            ));
        }

        for (ChargeRowSlot c : chargeSlots) {
            Ledger cl = c.cmbChargeLedger.getValue();
            BigDecimal amt = parseDecimal(c.txtAmount.getText());
            BigDecimal gstRate = parseDecimal(c.txtGstRate.getText());
            if (cl != null && MoneyUtils.isPositive(amt)) {
                GstTaxCalculator.GstSplit split = GstTaxCalculator.calculate(amt, gstRate, companyStateCode, pos);
                lines.add(new VoucherItemLine(
                        0L, lineNo++, LineKind.CHARGE,
                        null, cl.name(), cl.id(), cl.name(),
                        null, null, null,
                        BigDecimal.ONE, null, amt, MoneyUtils.ZERO,
                        amt, gstRate, split.cgstAmount(), split.sgstAmount(), split.igstAmount(),
                        MoneyUtils.ZERO, split.invoiceTotal()
                ));
            }
        }

        return lines;
    }

    private BigDecimal resolveStandardRate(StockItem item) {
        if (item == null || shell == null) return MoneyUtils.ZERO;
        VoucherParentType type = shell.strategy().voucherType();
        if (type == VoucherParentType.SALES || type == VoucherParentType.CREDIT_NOTE) {
            return MoneyUtils.isPositive(item.stdSellingRate()) ? item.stdSellingRate() : MoneyUtils.ZERO;
        }
        return MoneyUtils.isPositive(item.stdPurchaseRate()) ? item.stdPurchaseRate() : MoneyUtils.ZERO;
    }

    private String buildDispatchJson() {
        String doc = trimOrNull(txtDispatchDoc.getText());
        String dest = trimOrNull(txtDestination.getText());
        String order = trimOrNull(txtBuyerOrder.getText());
        if (doc == null && dest == null && order == null) return null;
        return "{\"doc\":\"" + safeJson(doc) + "\",\"dest\":\"" + safeJson(dest) + "\",\"order\":\"" + safeJson(order) + "\"}";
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

    private static String safeJson(String s) {
        return s == null ? "" : s.replace("\"", "\\\"");
    }

    private static boolean isOwnedBy(Node focusOwner, Node control) {
        Node cur = focusOwner;
        while (cur != null) {
            if (cur == control) return true;
            cur = cur.getParent();
        }
        return false;
    }
}

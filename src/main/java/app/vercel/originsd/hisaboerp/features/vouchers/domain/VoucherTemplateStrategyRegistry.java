package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Open/Closed registry mapping each {@link VoucherParentType} to its specialized
 * {@link VoucherTemplateStrategy}. New voucher types can be registered without modifying
 * the shared VoucherShell or posting engine.
 */
public final class VoucherTemplateStrategyRegistry {

    public static final String F12_SIDE_LABELS = "sideLabelStyle";
    public static final String F12_SHOW_DISCOUNT = "showDiscountColumn";
    public static final String F12_SHOW_GODOWN = "showGodownColumn";
    public static final String F12_BILL_BY_BILL = "enableBillByBill";
    public static final String F12_ALLOW_CASH_BANK_JOURNAL = "allowCashBankInJournal";
    public static final String F12_BUYER_DISPATCH = "showBuyerDispatchDetails";
    public static final String F12_COST_CENTRE = "showCostCentre";
    public static final String F12_CASH_DENOMINATION = "enableCashDenomination";
    public static final String F12_PRINT_AFTER_SAVE = "printImmediatelyAfterSave";

    public record StandardTemplateStrategy(
            VoucherParentType voucherType,
            VoucherTemplateMode defaultTemplateMode,
            List<VoucherTemplateMode> supportedModes,
            String badgeStyleClass,
            String headerTitle,
            String subtitleHint,
            boolean supportsBillWise,
            boolean supportsBankAllocation,
            boolean supportsGst,
            boolean supportsInventory,
            boolean supportsCostCentre,
            boolean requiresOriginalInvoiceRef,
            boolean requiresSupplierInvoiceRef,
            boolean blocksCashBankByDefault,
            Set<String> strictlyAllowedGroups,
            Set<String> prioritizedHeaderGroups,
            Set<String> prioritizedDetailGroups,
            List<String> relevantF12Toggles
    ) implements VoucherTemplateStrategy {
        public StandardTemplateStrategy {
            supportedModes = List.copyOf(supportedModes);
            strictlyAllowedGroups = Set.copyOf(strictlyAllowedGroups);
            prioritizedHeaderGroups = Set.copyOf(prioritizedHeaderGroups);
            prioritizedDetailGroups = Set.copyOf(prioritizedDetailGroups);
            relevantF12Toggles = List.copyOf(relevantF12Toggles);
        }
    }

    private final Map<VoucherParentType, VoucherTemplateStrategy> strategies = new EnumMap<>(VoucherParentType.class);

    public VoucherTemplateStrategyRegistry() {
        registerDefaults();
    }

    public static VoucherTemplateStrategyRegistry createDefault() {
        return new VoucherTemplateStrategyRegistry();
    }

    private void registerDefaults() {
        register(new StandardTemplateStrategy(
                VoucherParentType.CONTRA,
                VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                List.of(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-contra",
                "Contra Voucher",
                "Internal Cash & Bank Transfers",
                false, true, false, false, false, false, false, false,
                VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS,
                VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS,
                VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS,
                List.of(F12_SIDE_LABELS, F12_CASH_DENOMINATION, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.PAYMENT,
                VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                List.of(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-payment",
                "Payment Voucher",
                "Outgoing Payments to Suppliers & Expenses",
                true, true, false, false, true, false, false, false,
                Set.of(),
                VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS,
                VoucherTypeRuleRegistry.EXPENSE_AND_PARTY_GROUPS,
                List.of(F12_SIDE_LABELS, F12_BILL_BY_BILL, F12_COST_CENTRE, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.RECEIPT,
                VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                List.of(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-receipt",
                "Receipt Voucher",
                "Incoming Receipts from Customers & Income",
                true, true, false, false, true, false, false, false,
                Set.of(),
                VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS,
                VoucherTypeRuleRegistry.INCOME_AND_PARTY_GROUPS,
                List.of(F12_SIDE_LABELS, F12_BILL_BY_BILL, F12_COST_CENTRE, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.JOURNAL,
                VoucherTemplateMode.DOUBLE_ENTRY,
                List.of(VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-journal",
                "Journal Voucher",
                "Non-Cash Adjustments, Provisions & Statutory Entries",
                true, false, false, false, true, false, false, true,
                Set.of(),
                Set.of(),
                Set.of(),
                List.of(F12_SIDE_LABELS, F12_ALLOW_CASH_BANK_JOURNAL, F12_COST_CENTRE, F12_BILL_BY_BILL, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.SALES,
                VoucherTemplateMode.ITEM_INVOICE,
                List.of(VoucherTemplateMode.ITEM_INVOICE, VoucherTemplateMode.ACCOUNTING_INVOICE, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-sales",
                "Sales Voucher",
                "Tax Invoice, Revenue & Outward Stock",
                true, false, true, true, true, false, false, false,
                Set.of(),
                VoucherTypeRuleRegistry.PARTY_AND_CASH_GROUPS,
                VoucherTypeRuleRegistry.SALES_DETAIL_GROUPS,
                List.of(F12_SHOW_DISCOUNT, F12_SHOW_GODOWN, F12_BUYER_DISPATCH, F12_BILL_BY_BILL, F12_SIDE_LABELS, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.PURCHASE,
                VoucherTemplateMode.ITEM_INVOICE,
                List.of(VoucherTemplateMode.ITEM_INVOICE, VoucherTemplateMode.ACCOUNTING_INVOICE, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-purchase",
                "Purchase Voucher",
                "Supplier Bill, ITC & Inward Stock",
                true, false, true, true, true, false, true, false,
                Set.of(),
                VoucherTypeRuleRegistry.PARTY_AND_CASH_GROUPS,
                VoucherTypeRuleRegistry.PURCHASE_DETAIL_GROUPS,
                List.of(F12_SHOW_DISCOUNT, F12_SHOW_GODOWN, F12_BILL_BY_BILL, F12_SIDE_LABELS, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.CREDIT_NOTE,
                VoucherTemplateMode.ITEM_INVOICE,
                List.of(VoucherTemplateMode.ITEM_INVOICE, VoucherTemplateMode.ACCOUNTING_INVOICE, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-note",
                "Credit Note",
                "Sales Return & Output Tax Adjustment",
                true, false, true, true, false, true, false, false,
                Set.of(),
                VoucherTypeRuleRegistry.PARTY_AND_CASH_GROUPS,
                VoucherTypeRuleRegistry.SALES_DETAIL_GROUPS,
                List.of(F12_SHOW_DISCOUNT, F12_SHOW_GODOWN, F12_BILL_BY_BILL, F12_SIDE_LABELS, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.DEBIT_NOTE,
                VoucherTemplateMode.ITEM_INVOICE,
                List.of(VoucherTemplateMode.ITEM_INVOICE, VoucherTemplateMode.ACCOUNTING_INVOICE, VoucherTemplateMode.DOUBLE_ENTRY),
                "voucher-badge-note",
                "Debit Note",
                "Purchase Return & Input Tax Adjustment",
                true, false, true, true, false, true, false, false,
                Set.of(),
                VoucherTypeRuleRegistry.PARTY_AND_CASH_GROUPS,
                VoucherTypeRuleRegistry.PURCHASE_DETAIL_GROUPS,
                List.of(F12_SHOW_DISCOUNT, F12_SHOW_GODOWN, F12_BILL_BY_BILL, F12_SIDE_LABELS, F12_PRINT_AFTER_SAVE)
        ));

        register(new StandardTemplateStrategy(
                VoucherParentType.STOCK_JOURNAL,
                VoucherTemplateMode.STOCK_JOURNAL,
                List.of(VoucherTemplateMode.STOCK_JOURNAL),
                "voucher-badge-stock",
                "Stock Journal",
                "Godown Transfer & Manufacturing Consumption / Production",
                false, false, false, true, false, false, false, false,
                Set.of(),
                Set.of(),
                Set.of(),
                List.of(F12_SHOW_GODOWN, F12_PRINT_AFTER_SAVE)
        ));
    }

    public void register(VoucherTemplateStrategy strategy) {
        Objects.requireNonNull(strategy, "strategy must not be null");
        strategies.put(strategy.voucherType(), strategy);
    }

    public VoucherTemplateStrategy getStrategy(VoucherParentType type) {
        Objects.requireNonNull(type, "type must not be null");
        VoucherTemplateStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new IllegalArgumentException("No template strategy registered for voucher type: " + type);
        }
        return strategy;
    }
}

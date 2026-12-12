package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Open/Closed registry of {@link VoucherBehaviorProfile} definitions for every voucher type,
 * plus context-aware ledger prioritization helpers.
 */
public final class VoucherTypeRuleRegistry {

    public static final Set<String> CASH_AND_BANK_GROUPS = Set.of(
            "Cash-in-Hand", "Bank Accounts", "Bank OD A/c", "Bank OD/OCC"
    );
    public static final Set<String> PARTY_AND_CASH_GROUPS = Set.of(
            "Sundry Debtors", "Sundry Creditors", "Cash-in-Hand", "Bank Accounts", "Bank OD A/c", "Bank OD/OCC"
    );
    public static final Set<String> SALES_DETAIL_GROUPS = Set.of(
            "Sales Accounts", "Direct Incomes", "Indirect Incomes", "Duties & Taxes"
    );
    public static final Set<String> PURCHASE_DETAIL_GROUPS = Set.of(
            "Purchase Accounts", "Direct Expenses", "Indirect Expenses", "Duties & Taxes", "Fixed Assets"
    );
    public static final Set<String> EXPENSE_AND_PARTY_GROUPS = Set.of(
            "Indirect Expenses", "Direct Expenses", "Sundry Creditors", "Fixed Assets", "Duties & Taxes", "Provisions"
    );
    public static final Set<String> INCOME_AND_PARTY_GROUPS = Set.of(
            "Sundry Debtors", "Indirect Incomes", "Direct Incomes", "Sales Accounts", "Duties & Taxes"
    );

    public record StandardProfile(
            VoucherParentType voucherType,
            VoucherEntryMode defaultEntryMode,
            boolean supportsSingleEntry,
            DrCr doubleEntryStartingSide,
            DrCr singleEntryHeaderSide,
            String singleEntryHeaderLabel,
            String hintText,
            String refPromptText,
            Set<String> prioritizedHeaderGroups,
            Set<String> strictlyAllowedGroups,
            Set<String> prioritizedDetailGroups
    ) implements VoucherBehaviorProfile {
    }

    private final Map<VoucherParentType, VoucherBehaviorProfile> profiles = new EnumMap<>(VoucherParentType.class);

    public VoucherTypeRuleRegistry() {
        registerDefaults();
    }

    public static VoucherTypeRuleRegistry createDefault() {
        return new VoucherTypeRuleRegistry();
    }

    private void registerDefaults() {
        register(new StandardProfile(
                VoucherParentType.CONTRA,
                VoucherEntryMode.SINGLE_ENTRY,
                true,
                DrCr.CR,
                DrCr.DR,
                "Destination Account (Cash / Bank):",
                "Cash / Bank transfers only",
                "Cheque / Cash / UTR Ref",
                CASH_AND_BANK_GROUPS,
                CASH_AND_BANK_GROUPS,
                CASH_AND_BANK_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.PAYMENT,
                VoucherEntryMode.SINGLE_ENTRY,
                true,
                DrCr.DR,
                DrCr.CR,
                "Paid From (Cash / Bank):",
                "Money paid via Cash or Bank",
                "Cheque / UTR / UPI Ref",
                CASH_AND_BANK_GROUPS,
                Set.of(),
                EXPENSE_AND_PARTY_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.RECEIPT,
                VoucherEntryMode.SINGLE_ENTRY,
                true,
                DrCr.CR,
                DrCr.DR,
                "Deposit To (Cash / Bank):",
                "Money received into Cash or Bank",
                "Cheque / UTR / UPI Ref",
                CASH_AND_BANK_GROUPS,
                Set.of(),
                INCOME_AND_PARTY_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.JOURNAL,
                VoucherEntryMode.DOUBLE_ENTRY,
                true,
                DrCr.DR,
                DrCr.CR,
                "Primary Account:",
                "Adjustment & non-cash entries",
                "Memo / Adjustment Ref",
                Set.of(),
                Set.of(),
                Set.of()
        ));
        register(new StandardProfile(
                VoucherParentType.SALES,
                VoucherEntryMode.SINGLE_ENTRY,
                true,
                DrCr.DR,
                DrCr.DR,
                "Party Account (Debtor / Cash / Bank):",
                "GST Outward Supply",
                "PO / Dispatch / Invoice #",
                PARTY_AND_CASH_GROUPS,
                Set.of(),
                SALES_DETAIL_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.PURCHASE,
                VoucherEntryMode.SINGLE_ENTRY,
                true,
                DrCr.CR,
                DrCr.CR,
                "Party Account (Creditor / Cash / Bank):",
                "GST Inward Supply",
                "Supplier Invoice #",
                PARTY_AND_CASH_GROUPS,
                Set.of(),
                PURCHASE_DETAIL_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.CREDIT_NOTE,
                VoucherEntryMode.DOUBLE_ENTRY,
                true,
                DrCr.CR,
                DrCr.CR,
                "Party Account (Debtor / Cash / Bank):",
                "GST Sales Return / Credit Note",
                "Original Sales Invoice #",
                PARTY_AND_CASH_GROUPS,
                Set.of(),
                SALES_DETAIL_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.DEBIT_NOTE,
                VoucherEntryMode.DOUBLE_ENTRY,
                true,
                DrCr.DR,
                DrCr.DR,
                "Party Account (Creditor / Cash / Bank):",
                "GST Purchase Return / Debit Note",
                "Original Purchase Invoice #",
                PARTY_AND_CASH_GROUPS,
                Set.of(),
                PURCHASE_DETAIL_GROUPS
        ));
        register(new StandardProfile(
                VoucherParentType.STOCK_JOURNAL,
                VoucherEntryMode.DOUBLE_ENTRY,
                false,
                DrCr.DR,
                DrCr.DR,
                "Primary Account:",
                "Inventory In/Out movement",
                "Transfer / Batch Ref",
                Set.of(),
                Set.of(),
                Set.of()
        ));
    }

    public void register(VoucherBehaviorProfile profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        profiles.put(profile.voucherType(), profile);
    }

    public VoucherBehaviorProfile getProfile(VoucherParentType type) {
        Objects.requireNonNull(type, "type must not be null");
        VoucherBehaviorProfile profile = profiles.get(type);
        if (profile == null) {
            throw new IllegalArgumentException("No behavior profile registered for voucher type: " + type);
        }
        return profile;
    }

    /**
     * Returns ledgers filtered by strict group rules (when non-empty) and ordered so that
     * {@code prioritizedGroups} appear at the top for 1-2 keystroke selection.
     */
    public static List<Ledger> filterAndPrioritize(
            List<Ledger> allLedgers,
            Set<String> strictlyAllowedGroups,
            Set<String> prioritizedGroups
    ) {
        if (allLedgers == null || allLedgers.isEmpty()) {
            return List.of();
        }
        List<Ledger> eligible = (strictlyAllowedGroups != null && !strictlyAllowedGroups.isEmpty())
                ? allLedgers.stream()
                .filter(l -> l.groupName() != null && strictlyAllowedGroups.contains(l.groupName()))
                .toList()
                : allLedgers;

        if (prioritizedGroups == null || prioritizedGroups.isEmpty()) {
            return List.copyOf(eligible);
        }

        List<Ledger> preferred = new ArrayList<>();
        List<Ledger> remaining = new ArrayList<>();
        for (Ledger l : eligible) {
            if (l.groupName() != null && prioritizedGroups.contains(l.groupName())) {
                preferred.add(l);
            } else {
                remaining.add(l);
            }
        }
        List<Ledger> combined = new ArrayList<>(eligible.size());
        combined.addAll(preferred);
        combined.addAll(remaining);
        return List.copyOf(combined);
    }
}

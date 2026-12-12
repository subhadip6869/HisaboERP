package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.util.List;
import java.util.Set;

/**
 * Open/Closed strategy contract defining specialized UI template selection,
 * mode cycling (Ctrl+H), visual differentiation badge, F12 options, and domain rules
 * for each {@link VoucherParentType}.
 */
public interface VoucherTemplateStrategy {

    VoucherParentType voucherType();

    VoucherTemplateMode defaultTemplateMode();

    List<VoucherTemplateMode> supportedModes();

    default VoucherTemplateMode nextMode(VoucherTemplateMode current) {
        List<VoucherTemplateMode> modes = supportedModes();
        if (modes.isEmpty()) {
            return defaultTemplateMode();
        }
        int idx = modes.indexOf(current);
        if (idx < 0) {
            return modes.getFirst();
        }
        return modes.get((idx + 1) % modes.size());
    }

    default boolean supportsMode(VoucherTemplateMode mode) {
        return mode != null && supportedModes().contains(mode);
    }

    String badgeStyleClass();

    String headerTitle();

    String subtitleHint();

    boolean supportsBillWise();

    boolean supportsBankAllocation();

    boolean supportsGst();

    boolean supportsInventory();

    boolean supportsCostCentre();

    boolean requiresOriginalInvoiceRef();

    boolean requiresSupplierInvoiceRef();

    boolean blocksCashBankByDefault();

    Set<String> strictlyAllowedGroups();

    Set<String> prioritizedHeaderGroups();

    Set<String> prioritizedDetailGroups();

    List<String> relevantF12Toggles();

    default List<Ledger> filterHeaderLedgers(List<Ledger> allLedgers) {
        return VoucherTypeRuleRegistry.filterAndPrioritize(
                allLedgers,
                strictlyAllowedGroups(),
                prioritizedHeaderGroups()
        );
    }

    default List<Ledger> filterDetailLedgers(List<Ledger> allLedgers, VoucherF12Config config) {
        List<Ledger> base = VoucherTypeRuleRegistry.filterAndPrioritize(
                allLedgers,
                strictlyAllowedGroups(),
                prioritizedDetailGroups()
        );
        if (blocksCashBankByDefault() && (config == null || !config.allowCashBankInJournal())) {
            return base.stream()
                    .filter(l -> l.groupName() == null || !VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS.contains(l.groupName()))
                    .toList();
        }
        return base;
    }
}

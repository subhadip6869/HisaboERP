package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Contra (F4) strategy: enforces strict double-entry AND ensures every line
 * belongs to Cash-in-Hand, Bank Accounts, or Bank OD A/c.
 */
public final class ContraVoucherStrategy implements VoucherPostingStrategy {

    public static final Set<String> CASH_BANK_GROUPS = VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS;

    private final LedgerQueryRepository ledgerRepo;

    public ContraVoucherStrategy(LedgerQueryRepository ledgerRepo) {
        this.ledgerRepo = Objects.requireNonNull(ledgerRepo);
    }

    @Override
    public VoucherParentType supportedType() {
        return VoucherParentType.CONTRA;
    }

    @Override
    public void validate(Voucher voucher) {
        List<EntryLine> lines = voucher.entries().stream()
                .map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount()))
                .toList();
        DoubleEntryValidator.validate(lines);

        for (VoucherEntry entry : voucher.entries()) {
            Ledger ledger = ledgerRepo.findById(entry.ledgerId())
                    .orElseThrow(() -> new AccountingValidationException("Ledger not found: " + entry.ledgerId()));
            if (!CASH_BANK_GROUPS.contains(ledger.groupName())) {
                throw new AccountingValidationException(
                        "Contra voucher only allows Cash or Bank ledgers. Invalid ledger: '"
                                + ledger.name() + "' (" + ledger.groupName() + ")"
                );
            }
        }
    }
}

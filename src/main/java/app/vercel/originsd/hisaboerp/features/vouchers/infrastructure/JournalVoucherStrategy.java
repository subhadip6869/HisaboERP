package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;

import java.util.List;
import java.util.Objects;

/**
 * Journal (F7) strategy: enforces strict double-entry and blocks Cash/Bank ledgers
 * by default unless explicitly permitted via F12 ("Allow Cash/Bank in Journal").
 */
public final class JournalVoucherStrategy implements VoucherPostingStrategy {

    private final LedgerQueryRepository ledgerRepo;
    private final VoucherConfigRepository configRepo;

    public JournalVoucherStrategy(LedgerQueryRepository ledgerRepo, VoucherConfigRepository configRepo) {
        this.ledgerRepo = Objects.requireNonNull(ledgerRepo);
        this.configRepo = configRepo;
    }

    @Override
    public VoucherParentType supportedType() {
        return VoucherParentType.JOURNAL;
    }

    @Override
    public void validate(Voucher voucher) {
        List<EntryLine> lines = voucher.entries().stream()
                .map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount()))
                .toList();
        DoubleEntryValidator.validate(lines);

        boolean allowCashBank = configRepo != null && configRepo.loadConfig().allowCashBankInJournal();
        if (!allowCashBank) {
            for (VoucherEntry entry : voucher.entries()) {
                Ledger ledger = ledgerRepo.findById(entry.ledgerId())
                        .orElseThrow(() -> new AccountingValidationException("Ledger not found: " + entry.ledgerId()));
                if (ledger.groupName() != null && VoucherTypeRuleRegistry.CASH_AND_BANK_GROUPS.contains(ledger.groupName())) {
                    throw new AccountingValidationException(
                            "Journal voucher blocks Cash/Bank ledger '" + ledger.name()
                                    + "' by default. Enable 'Allow Cash/Bank in Journal' in F12 Configure if required."
                    );
                }
            }
        }
    }
}

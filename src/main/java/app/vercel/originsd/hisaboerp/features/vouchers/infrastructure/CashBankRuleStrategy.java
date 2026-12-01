package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;

import java.util.List;
import java.util.Objects;

/**
 * Payment (F5) & Receipt (F6) strategy: enforces strict double-entry AND ensures
 * at least one Cash/Bank line is on the expected side (CR for Payment, DR for Receipt).
 */
public final class CashBankRuleStrategy implements VoucherPostingStrategy {

    private final VoucherParentType type;
    private final DrCr requiredCashBankSide;
    private final LedgerQueryRepository ledgerRepo;

    public CashBankRuleStrategy(
            VoucherParentType type,
            DrCr requiredCashBankSide,
            LedgerQueryRepository ledgerRepo
    ) {
        this.type = Objects.requireNonNull(type);
        this.requiredCashBankSide = Objects.requireNonNull(requiredCashBankSide);
        this.ledgerRepo = Objects.requireNonNull(ledgerRepo);
    }

    @Override
    public VoucherParentType supportedType() {
        return type;
    }

    @Override
    public void validate(Voucher voucher) {
        List<EntryLine> lines = voucher.entries().stream()
                .map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount()))
                .toList();
        DoubleEntryValidator.validate(lines);

        boolean hasCashOrBankOnRequiredSide = false;
        for (VoucherEntry entry : voucher.entries()) {
            if (entry.entryType() == requiredCashBankSide) {
                Ledger ledger = ledgerRepo.findById(entry.ledgerId())
                        .orElseThrow(() -> new AccountingValidationException("Ledger not found: " + entry.ledgerId()));
                if (ContraVoucherStrategy.CASH_BANK_GROUPS.contains(ledger.groupName())) {
                    hasCashOrBankOnRequiredSide = true;
                    break;
                }
            }
        }
        if (!hasCashOrBankOnRequiredSide) {
            throw new AccountingValidationException(
                    type.getDisplayName() + " voucher must have at least one Cash or Bank ledger on the "
                            + requiredCashBankSide.getLabel() + " side."
            );
        }
    }
}

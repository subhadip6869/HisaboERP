package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;

import java.util.List;

/**
 * Posting strategy for Stock Journal (Alt+F7): requires at least one inventory movement line,
 * and validates any optional accounting lines with strict double-entry if present.
 */
public final class StockJournalStrategy implements VoucherPostingStrategy {

    @Override
    public VoucherParentType supportedType() {
        return VoucherParentType.STOCK_JOURNAL;
    }

    @Override
    public void validate(Voucher voucher) {
        if (voucher.inventoryEntries().isEmpty()) {
            throw new AccountingValidationException("Stock Journal must contain at least one inventory movement line.");
        }
        if (!voucher.entries().isEmpty()) {
            List<EntryLine> lines = voucher.entries().stream()
                    .map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount()))
                    .toList();
            DoubleEntryValidator.validate(lines);
        }
    }
}

package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;

import java.util.List;
import java.util.Objects;

/**
 * Standard double-entry validation strategy for accounting vouchers
 * (Contra, Payment, Receipt, Journal, Sales, Purchase, Credit Note, Debit Note).
 */
public final class StandardDoubleEntryStrategy implements VoucherPostingStrategy {

    private final VoucherParentType type;

    public StandardDoubleEntryStrategy(VoucherParentType type) {
        this.type = Objects.requireNonNull(type, "type must not be null");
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
    }
}

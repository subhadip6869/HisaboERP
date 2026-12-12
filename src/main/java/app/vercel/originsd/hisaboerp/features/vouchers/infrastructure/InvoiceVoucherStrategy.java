package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategy;

import java.util.List;
import java.util.Objects;

/**
 * Posting validation strategy for Sales (F8), Purchase (F9), Credit Note (Ctrl+F8),
 * and Debit Note (Ctrl+F9): enforces strict double-entry and mandatory Original Invoice
 * reference metadata for Credit and Debit Notes.
 */
public final class InvoiceVoucherStrategy implements VoucherPostingStrategy {

    private final VoucherParentType type;

    public InvoiceVoucherStrategy(VoucherParentType type) {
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

        if (type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE) {
            if (voucher.originalInvoiceNo() == null || voucher.originalInvoiceNo().isBlank()) {
                throw new AccountingValidationException(
                        type.getDisplayName() + " requires Original Invoice Number."
                );
            }
            if (voucher.originalInvoiceDate() == null) {
                throw new AccountingValidationException(
                        type.getDisplayName() + " requires Original Invoice Date."
                );
            }
            if (voucher.noteReason() == null || voucher.noteReason().isBlank()) {
                throw new AccountingValidationException(
                        type.getDisplayName() + " requires a Reason for Issuing Note."
                );
            }
        }
    }
}

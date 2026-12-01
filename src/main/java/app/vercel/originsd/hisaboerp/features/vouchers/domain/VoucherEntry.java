package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Single Debit/Credit accounting line within a voucher.
 */
public record VoucherEntry(
        long id,
        int lineNo,
        long ledgerId,
        String ledgerName,
        DrCr entryType,
        BigDecimal amount,
        Long costCentreId,
        String narration,
        String instrumentNo,
        LocalDate instrumentDate
) {
    public VoucherEntry {
        if (ledgerId <= 0) {
            throw new IllegalArgumentException("ledgerId must be positive");
        }
        Objects.requireNonNull(entryType, "entryType must not be null");
        amount = MoneyUtils.scaleInternal(amount);
    }
}

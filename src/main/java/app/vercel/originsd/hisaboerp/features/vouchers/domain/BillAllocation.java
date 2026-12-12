package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Bill-by-bill settlement or reference allocation line linked to a voucher and party ledger.
 */
public record BillAllocation(
        long id,
        long voucherId,
        Long voucherEntryId,
        long ledgerId,
        String ledgerName,
        BillRefType refType,
        String billName,
        LocalDate billDate,
        LocalDate dueDate,
        DrCr drCr,
        BigDecimal amount,
        Long settledAgainstBillId
) {
    public BillAllocation {
        if (ledgerId <= 0) {
            throw new IllegalArgumentException("ledgerId must be positive");
        }
        Objects.requireNonNull(refType, "refType must not be null");
        if (billName == null || billName.isBlank()) {
            billName = refType == BillRefType.ON_ACCOUNT ? "On Account" : "Ref";
        } else {
            billName = billName.trim();
        }
        Objects.requireNonNull(drCr, "drCr must not be null");
        amount = MoneyUtils.scaleInternal(amount);
    }
}

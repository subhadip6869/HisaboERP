package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Cost Centre split allocation for a single voucher ledger line.
 */
public record CostCentreAllocation(
        long id,
        long voucherId,
        Long voucherEntryId,
        long ledgerId,
        long costCentreId,
        String costCentreName,
        DrCr entryType,
        BigDecimal amount
) {
    public CostCentreAllocation {
        if (costCentreId <= 0) {
            throw new IllegalArgumentException("costCentreId must be positive");
        }
        Objects.requireNonNull(entryType, "entryType must not be null");
        amount = MoneyUtils.scaleInternal(amount);
    }
}

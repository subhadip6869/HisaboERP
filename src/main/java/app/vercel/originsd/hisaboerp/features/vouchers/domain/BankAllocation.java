package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Banking instrument and cash denomination metadata linked to a bank or cash line in a voucher.
 */
public record BankAllocation(
        long id,
        long voucherId,
        Long voucherEntryId,
        long bankLedgerId,
        String bankLedgerName,
        BankTransactionType transactionType,
        String instrumentNo,
        LocalDate instrumentDate,
        String favouringName,
        String bankName,
        String branchName,
        String utrNo,
        BigDecimal amount,
        String denominationJson
) {
    public BankAllocation {
        if (bankLedgerId <= 0) {
            throw new IllegalArgumentException("bankLedgerId must be positive");
        }
        Objects.requireNonNull(transactionType, "transactionType must not be null");
        amount = MoneyUtils.scaleInternal(amount);
    }
}

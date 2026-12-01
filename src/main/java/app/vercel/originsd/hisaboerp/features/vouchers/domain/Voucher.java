package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain aggregate representing an Accounting and/or Inventory Voucher.
 */
public record Voucher(
        long id,
        String voucherNumber,
        long voucherTypeId,
        VoucherParentType voucherTypeCode,
        LocalDate voucherDate,
        LocalDate effectiveDate,
        String referenceNo,
        LocalDate referenceDate,
        Long partyLedgerId,
        String partyLedgerName,
        String narration,
        BigDecimal totalAmount,
        VoucherStatus status,
        boolean optional,
        String placeOfSupplyStateCode,
        List<VoucherEntry> entries,
        List<VoucherInventoryEntry> inventoryEntries
) {
    public Voucher {
        Objects.requireNonNull(voucherTypeCode, "voucherTypeCode must not be null");
        Objects.requireNonNull(voucherDate, "voucherDate must not be null");
        if (effectiveDate == null) {
            effectiveDate = voucherDate;
        }
        totalAmount = MoneyUtils.scaleInternal(totalAmount);
        if (status == null) {
            status = VoucherStatus.POSTED;
        }
        entries = entries == null ? List.of() : List.copyOf(entries);
        inventoryEntries = inventoryEntries == null ? List.of() : List.copyOf(inventoryEntries);
    }
}

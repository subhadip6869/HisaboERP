package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.VoucherTdsEntry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain aggregate representing an Accounting and/or Inventory Voucher,
 * including specialized invoice lines, bill-by-bill allocations, bank allocations,
 * and Credit/Debit Note / Statutory reference metadata.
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
        List<VoucherInventoryEntry> inventoryEntries,
        VoucherTemplateMode entryMode,
        String originalInvoiceNo,
        LocalDate originalInvoiceDate,
        String noteReason,
        String statutoryAdjustmentReason,
        String dispatchDetails,
        List<VoucherItemLine> itemLines,
        List<BillAllocation> billAllocations,
        List<BankAllocation> bankAllocations,
        List<CostCentreAllocation> costCentreAllocations,
        List<VoucherTdsEntry> tdsEntries
) {
    /**
     * Backward-compatible constructor preserving existing 26-parameter callers.
     */
    public Voucher(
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
            List<VoucherInventoryEntry> inventoryEntries,
            VoucherTemplateMode entryMode,
            String originalInvoiceNo,
            LocalDate originalInvoiceDate,
            String noteReason,
            String statutoryAdjustmentReason,
            String dispatchDetails,
            List<VoucherItemLine> itemLines,
            List<BillAllocation> billAllocations,
            List<BankAllocation> bankAllocations
    ) {
        this(
                id, voucherNumber, voucherTypeId, voucherTypeCode,
                voucherDate, effectiveDate, referenceNo, referenceDate,
                partyLedgerId, partyLedgerName, narration, totalAmount,
                status, optional, placeOfSupplyStateCode, entries, inventoryEntries,
                entryMode, originalInvoiceNo, originalInvoiceDate,
                noteReason, statutoryAdjustmentReason, dispatchDetails,
                itemLines, billAllocations, bankAllocations,
                List.of(), List.of()
        );
    }
    /**
     * Backward-compatible constructor preserving existing 17-parameter callers.
     */
    public Voucher(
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
        this(
                id, voucherNumber, voucherTypeId, voucherTypeCode,
                voucherDate, effectiveDate, referenceNo, referenceDate,
                partyLedgerId, partyLedgerName, narration, totalAmount,
                status, optional, placeOfSupplyStateCode, entries, inventoryEntries,
                null, null, null, null, null, null,
                List.of(), List.of(), List.of()
        );
    }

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
                itemLines = itemLines == null ? List.of() : List.copyOf(itemLines);
        billAllocations = billAllocations == null ? List.of() : List.copyOf(billAllocations);
        bankAllocations = bankAllocations == null ? List.of() : List.copyOf(bankAllocations);
        costCentreAllocations = costCentreAllocations == null ? List.of() : List.copyOf(costCentreAllocations);
        tdsEntries = tdsEntries == null ? List.of() : List.copyOf(tdsEntries);
    }
}

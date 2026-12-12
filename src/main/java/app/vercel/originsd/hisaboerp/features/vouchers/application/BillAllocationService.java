package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Domain service managing Tally-style Bill-by-Bill references, pending receivable/payable
 * calculations, automatic New Ref / Against Ref generation, and settlement validation.
 */
public final class BillAllocationService {

    private final VoucherQueryRepository voucherQueryRepository;

    public BillAllocationService(VoucherQueryRepository voucherQueryRepository) {
        this.voucherQueryRepository = Objects.requireNonNull(voucherQueryRepository);
    }

    public List<PendingBill> findPendingBills(long ledgerId) {
        return findPendingBills(ledgerId, null);
    }

    public List<PendingBill> findPendingBills(long ledgerId, Long excludeVoucherId) {
        if (ledgerId <= 0) {
            return List.of();
        }
        return voucherQueryRepository.findPendingBillsByLedger(ledgerId, excludeVoucherId);
    }

    public static void validateAllocations(
            long ledgerId,
            BigDecimal entryAmount,
            List<BillAllocation> allocations
    ) {
        if (allocations == null || allocations.isEmpty()) {
            return;
        }
        BigDecimal expected = MoneyUtils.scaleInternal(entryAmount);
        BigDecimal totalAllocated = MoneyUtils.ZERO;

        for (BillAllocation alloc : allocations) {
            if (alloc == null) {
                throw new AccountingValidationException("Bill allocation entry must not be null.");
            }
            if (alloc.ledgerId() != ledgerId) {
                throw new AccountingValidationException(
                        "Bill allocation ledger mismatch for bill '" + alloc.billName() + "'.");
            }
            if (!MoneyUtils.isPositive(alloc.amount())) {
                throw new AccountingValidationException(
                        "Bill allocation amount for '" + alloc.billName() + "' must be greater than zero.");
            }
            if ((alloc.refType() == BillRefType.NEW_REF || alloc.refType() == BillRefType.AGAINST_REF)
                    && (alloc.billName() == null || alloc.billName().isBlank())) {
                throw new AccountingValidationException("Bill reference name is required for New/Against Ref.");
            }
            totalAllocated = MoneyUtils.add(totalAllocated, alloc.amount());
        }

        if (totalAllocated.compareTo(expected) > 0) {
            throw new AccountingValidationException(
                    "Total bill allocations (" + MoneyUtils.scaleDisplay(totalAllocated)
                            + ") exceed voucher entry amount (" + MoneyUtils.scaleDisplay(expected) + ").");
        }
    }

    /**
     * Auto-creates a New Ref allocation for Sales (DR on party) or Purchase (CR on party),
     * or an Against Ref adjustment for Credit Note / Debit Note against the original invoice.
     */
    public static BillAllocation buildAutoInvoiceBillAllocation(
            VoucherParentType voucherType,
            long partyLedgerId,
            String partyLedgerName,
            String billNumber,
            LocalDate billDate,
            int creditDays,
            BigDecimal amount,
            String originalInvoiceNo
    ) {
        Objects.requireNonNull(voucherType, "voucherType must not be null");
        LocalDate effectiveBillDate = billDate != null ? billDate : LocalDate.now();
        LocalDate dueDate = creditDays > 0 ? effectiveBillDate.plusDays(creditDays) : effectiveBillDate;

        return switch (voucherType) {
            case SALES -> new BillAllocation(
                    0L, 0L, null, partyLedgerId, partyLedgerName,
                    BillRefType.NEW_REF, billNumber, effectiveBillDate, dueDate,
                    DrCr.DR, amount, null
            );
            case PURCHASE -> new BillAllocation(
                    0L, 0L, null, partyLedgerId, partyLedgerName,
                    BillRefType.NEW_REF, billNumber, effectiveBillDate, dueDate,
                    DrCr.CR, amount, null
            );
            case CREDIT_NOTE -> new BillAllocation(
                    0L, 0L, null, partyLedgerId, partyLedgerName,
                    (originalInvoiceNo != null && !originalInvoiceNo.isBlank())
                            ? BillRefType.AGAINST_REF : BillRefType.ON_ACCOUNT,
                    (originalInvoiceNo != null && !originalInvoiceNo.isBlank())
                            ? originalInvoiceNo.trim() : "On Account",
                    effectiveBillDate, effectiveBillDate,
                    DrCr.CR, amount, null
            );
            case DEBIT_NOTE -> new BillAllocation(
                    0L, 0L, null, partyLedgerId, partyLedgerName,
                    (originalInvoiceNo != null && !originalInvoiceNo.isBlank())
                            ? BillRefType.AGAINST_REF : BillRefType.ON_ACCOUNT,
                    (originalInvoiceNo != null && !originalInvoiceNo.isBlank())
                            ? originalInvoiceNo.trim() : "On Account",
                    effectiveBillDate, effectiveBillDate,
                    DrCr.DR, amount, null
            );
            default -> throw new IllegalArgumentException(
                    "Auto invoice bill allocation not applicable for " + voucherType);
        };
    }
}

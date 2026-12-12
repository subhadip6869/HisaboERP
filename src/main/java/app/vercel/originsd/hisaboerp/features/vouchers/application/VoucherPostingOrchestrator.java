package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Domain posting coordinator validating specialized voucher rules (bill-by-bill allocations,
 * bank allocations, invoice lines) and delegating atomic SQLite ACID persistence to {@link VoucherService}.
 */
public final class VoucherPostingOrchestrator {

    private final VoucherService voucherService;
    private final BillAllocationService billAllocationService;

    public VoucherPostingOrchestrator(
            VoucherService voucherService,
            BillAllocationService billAllocationService
    ) {
        this.voucherService = Objects.requireNonNull(voucherService);
        this.billAllocationService = Objects.requireNonNull(billAllocationService);
    }

    public Voucher post(Voucher draft) {
        validateAllocations(draft);
        return voucherService.postVoucher(draft);
    }

    public Voucher update(long voucherId, Voucher updatedDraft) {
        validateAllocations(updatedDraft);
        return voucherService.updateVoucher(voucherId, updatedDraft);
    }

    public Voucher cancel(long voucherId) {
        return voucherService.cancelVoucher(voucherId);
    }

    public Voucher duplicate(long sourceVoucherId, LocalDate newDate) {
        return voucherService.duplicateVoucher(sourceVoucherId, newDate);
    }

    public Optional<Voucher> findById(long voucherId) {
        return voucherService.findById(voucherId);
    }

    public List<Voucher> listRecent(int limit) {
        return voucherService.listRecentVouchers(limit);
    }

    public List<PendingBill> findPendingBills(long ledgerId) {
        return billAllocationService.findPendingBills(ledgerId, null);
    }

    public List<PendingBill> findPendingBills(long ledgerId, Long excludeVoucherId) {
        return billAllocationService.findPendingBills(ledgerId, excludeVoucherId);
    }

    private void validateAllocations(Voucher draft) {
        Objects.requireNonNull(draft, "draft voucher must not be null");
        if (draft.billAllocations().isEmpty()) {
            return;
        }
        Map<Long, BigDecimal> ledgerAmounts = draft.entries().stream()
                .collect(Collectors.groupingBy(
                        VoucherEntry::ledgerId,
                        Collectors.reducing(MoneyUtils.ZERO, VoucherEntry::amount, MoneyUtils::add)
                ));
        Map<Long, List<BillAllocation>> byLedger = draft.billAllocations().stream()
                .collect(Collectors.groupingBy(BillAllocation::ledgerId));

        for (Map.Entry<Long, List<BillAllocation>> e : byLedger.entrySet()) {
            BigDecimal entryAmt = ledgerAmounts.getOrDefault(e.getKey(), MoneyUtils.ZERO);
            if (!MoneyUtils.isPositive(entryAmt)) {
                throw new AccountingValidationException(
                        "Bill allocations exist for ledgerId=" + e.getKey()
                                + " without a corresponding accounting entry.");
            }
            BillAllocationService.validateAllocations(e.getKey(), entryAmt, e.getValue());
        }

        if (draft.voucherTypeCode() == VoucherParentType.STOCK_JOURNAL && !draft.bankAllocations().isEmpty()) {
            throw new AccountingValidationException("Stock Journal cannot contain bank allocations.");
        }
    }
}

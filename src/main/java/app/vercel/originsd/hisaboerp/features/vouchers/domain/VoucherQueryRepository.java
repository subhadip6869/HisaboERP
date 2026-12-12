package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * ISP-segregated read repository for Vouchers, Bill Allocations, Bank Allocations, and Invoice Lines.
 */
public interface VoucherQueryRepository {

    Optional<Voucher> findById(long id);

    List<Voucher> findByDateRange(LocalDate from, LocalDate to);

    List<Voucher> findRecent(int limit);

    long resolveVoucherTypeId(VoucherParentType parentType);

    List<PendingBill> findPendingBillsByLedger(long ledgerId, Long excludeVoucherId);

    default List<PendingBill> findPendingBillsByLedger(long ledgerId) {
        return findPendingBillsByLedger(ledgerId, null);
    }

    Optional<BigDecimal> findLastItemRate(long stockItemId, VoucherParentType voucherType);

    List<CostCentre> findAllCostCentres();

    CostCentre getOrCreateCostCentre(String name);
}

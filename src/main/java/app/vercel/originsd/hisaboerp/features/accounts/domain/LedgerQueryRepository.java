package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * ISP-segregated read-only repository for Ledger queries.
 */
public interface LedgerQueryRepository {

    record LedgerVoucherStats(int postedVoucherCount, BigDecimal totalPostedDebits, BigDecimal totalPostedCredits) {
    }

    List<Ledger> findAllActive();

    List<Ledger> searchByName(String query);

    Optional<Ledger> findById(long id);

    Optional<Ledger> findByName(String name);

    List<Ledger> findByGroupNames(List<String> groupNames);

    LedgerVoucherStats getPostedVoucherStats(long ledgerId);

    /**
     * Computes exact signed ledger balance (Opening + Posted Debits - Posted Credits)
     * optionally bounded by {@code upToDate} and excluding {@code excludeVoucherId} (for Alter mode).
     */
    SignedAmount getLedgerBalance(long ledgerId, LocalDate upToDate, Long excludeVoucherId);
}

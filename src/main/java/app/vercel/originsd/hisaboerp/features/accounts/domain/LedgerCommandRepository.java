package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * ISP-segregated write repository for Ledger commands.
 */
public interface LedgerCommandRepository {

    Ledger create(Ledger ledger);

    void update(Ledger ledger);

    void updateCurrentBalance(Connection conn, long ledgerId, BigDecimal newBalance, DrCr newType) throws SQLException;

    /**
     * Recomputes and persists exact derived current balance from opening balance + all POSTED non-optional voucher entries.
     */
    void recomputeCurrentBalance(Connection conn, long ledgerId) throws SQLException;

    void softDelete(long ledgerId);
}

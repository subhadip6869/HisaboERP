package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * ISP-segregated write repository for Vouchers.
 */
public interface VoucherCommandRepository {

    String allocateNextVoucherNumber(Connection conn, long voucherTypeId) throws SQLException;

    Voucher insert(Connection conn, Voucher voucher) throws SQLException;

    void update(Connection conn, Voucher voucher) throws SQLException;

    void markCancelled(Connection conn, long voucherId) throws SQLException;
}

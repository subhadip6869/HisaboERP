package app.vercel.originsd.hisaboerp.features.accounts.domain;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Seeds a newly created company database with the 28 standard Account Groups,
 * default Cash & Profit and Loss A/c ledgers, 9 Voucher Types, and default Units/Godown.
 */
public interface CompanySeeder {

    void seedDefaults(Connection conn) throws SQLException;
}

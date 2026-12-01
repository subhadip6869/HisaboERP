package app.vercel.originsd.hisaboerp.features.company.domain;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Persistence contract for company_profile inside a .hisabo SQLite database.
 */
public interface CompanyRepository {

    void insert(Connection conn, CompanyProfile profile) throws SQLException;

    void update(Connection conn, CompanyProfile profile) throws SQLException;

    Optional<CompanyProfile> findProfile(Connection conn) throws SQLException;
}

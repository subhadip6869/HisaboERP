package app.vercel.originsd.hisaboerp.features.company.infrastructure;

import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;

/**
 * SQLite JDBC implementation of CompanyRepository.
 */
public final class SqliteCompanyRepository implements CompanyRepository {

    private static final String INSERT_SQL = """
            INSERT INTO company_profile (
                id, company_code, name, mailing_name, address, state_name, state_code,
                pincode, phone, email, gstin, pan, financial_year_start, books_beginning_from,
                base_currency_symbol, base_currency_name, decimal_places,
                enable_inventory, enable_gst, enable_tds, enable_cost_centres
            ) VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String UPDATE_SQL = """
            UPDATE company_profile SET
                name = ?, mailing_name = ?, address = ?, state_name = ?, state_code = ?,
                pincode = ?, phone = ?, email = ?, gstin = ?, pan = ?,
                enable_inventory = ?, enable_gst = ?, enable_tds = ?, enable_cost_centres = ?,
                updated_at = datetime('now')
            WHERE id = 1
            """;

    private static final String SELECT_SQL = """
            SELECT id, company_code, name, mailing_name, address, state_name, state_code,
                   pincode, phone, email, gstin, pan, financial_year_start, books_beginning_from,
                   base_currency_symbol, base_currency_name, decimal_places,
                   enable_inventory, enable_gst, enable_tds, enable_cost_centres
            FROM company_profile WHERE id = 1
            """;

    @Override
    public void insert(Connection conn, CompanyProfile p) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setString(1, p.companyCode());
            ps.setString(2, p.name());
            ps.setString(3, p.mailingName());
            ps.setString(4, p.address());
            ps.setString(5, p.stateName());
            ps.setString(6, p.stateCode());
            ps.setString(7, p.pincode());
            ps.setString(8, p.phone());
            ps.setString(9, p.email());
            ps.setString(10, p.gstin());
            ps.setString(11, p.pan());
            ps.setString(12, p.financialYearStart().toString());
            ps.setString(13, p.booksBeginningFrom().toString());
            ps.setString(14, p.baseCurrencySymbol());
            ps.setString(15, p.baseCurrencyName());
            ps.setInt(16, p.decimalPlaces());
            ps.setInt(17, p.enableInventory() ? 1 : 0);
            ps.setInt(18, p.enableGst() ? 1 : 0);
            ps.setInt(19, p.enableTds() ? 1 : 0);
            ps.setInt(20, p.enableCostCentres() ? 1 : 0);
            ps.executeUpdate();
        }
    }

    @Override
    public void update(Connection conn, CompanyProfile p) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE_SQL)) {
            ps.setString(1, p.name());
            ps.setString(2, p.mailingName());
            ps.setString(3, p.address());
            ps.setString(4, p.stateName());
            ps.setString(5, p.stateCode());
            ps.setString(6, p.pincode());
            ps.setString(7, p.phone());
            ps.setString(8, p.email());
            ps.setString(9, p.gstin());
            ps.setString(10, p.pan());
            ps.setInt(11, p.enableInventory() ? 1 : 0);
            ps.setInt(12, p.enableGst() ? 1 : 0);
            ps.setInt(13, p.enableTds() ? 1 : 0);
            ps.setInt(14, p.enableCostCentres() ? 1 : 0);
            ps.executeUpdate();
        }
    }

    @Override
    public Optional<CompanyProfile> findProfile(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT_SQL);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return Optional.empty();
            }
            return Optional.of(new CompanyProfile(
                    rs.getLong("id"),
                    rs.getString("company_code"),
                    rs.getString("name"),
                    rs.getString("mailing_name"),
                    rs.getString("address"),
                    rs.getString("state_name"),
                    rs.getString("state_code"),
                    rs.getString("pincode"),
                    rs.getString("phone"),
                    rs.getString("email"),
                    rs.getString("gstin"),
                    rs.getString("pan"),
                    LocalDate.parse(rs.getString("financial_year_start")),
                    LocalDate.parse(rs.getString("books_beginning_from")),
                    rs.getString("base_currency_symbol"),
                    rs.getString("base_currency_name"),
                    rs.getInt("decimal_places"),
                    rs.getInt("enable_inventory") == 1,
                    rs.getInt("enable_gst") == 1,
                    rs.getInt("enable_tds") == 1,
                    rs.getInt("enable_cost_centres") == 1
            ));
        }
    }
}

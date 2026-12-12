package app.vercel.originsd.hisaboerp.features.accounts.infrastructure;

import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountNature;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

/**
 * Seeds a newly created company database with the 28 standard Account Groups
 * (15 Primary + 13 Sub-Groups), default Cash & Profit and Loss A/c ledgers,
 * 9 standard Voucher Types, and default Inventory Units & Primary Godown.
 */
public final class DefaultCompanySeeder implements CompanySeeder {

    @Override
    public void seedDefaults(Connection conn) throws SQLException {
        Map<String, Long> groupIds = seed28AccountGroups(conn);
        seedDefaultLedgers(conn, groupIds);
        seedDefaultVoucherTypes(conn);
        seedDefaultInventoryMasters(conn);
    }

    private Map<String, Long> seed28AccountGroups(Connection conn) throws SQLException {
        Map<String, Long> ids = new HashMap<>();

        // 15 Primary Groups
        ids.put("Capital Account", insertGroup(conn, "Capital Account", null, AccountNature.LIABILITY, true, false, 1));
        ids.put("Loans (Liability)", insertGroup(conn, "Loans (Liability)", null, AccountNature.LIABILITY, true, false, 2));
        ids.put("Current Liabilities", insertGroup(conn, "Current Liabilities", null, AccountNature.LIABILITY, true, false, 3));
        ids.put("Fixed Assets", insertGroup(conn, "Fixed Assets", null, AccountNature.ASSET, true, false, 4));
        ids.put("Investments", insertGroup(conn, "Investments", null, AccountNature.ASSET, true, false, 5));
        ids.put("Current Assets", insertGroup(conn, "Current Assets", null, AccountNature.ASSET, true, false, 6));
        ids.put("Branch / Divisions", insertGroup(conn, "Branch / Divisions", null, AccountNature.LIABILITY, true, false, 7));
        ids.put("Misc. Expenses (ASSET)", insertGroup(conn, "Misc. Expenses (ASSET)", null, AccountNature.ASSET, true, false, 8));
        ids.put("Suspense A/c", insertGroup(conn, "Suspense A/c", null, AccountNature.LIABILITY, true, false, 9));
        ids.put("Sales Accounts", insertGroup(conn, "Sales Accounts", null, AccountNature.INCOME, true, true, 10));
        ids.put("Purchase Accounts", insertGroup(conn, "Purchase Accounts", null, AccountNature.EXPENSE, true, true, 11));
        ids.put("Direct Incomes", insertGroup(conn, "Direct Incomes", null, AccountNature.INCOME, true, true, 12));
        ids.put("Indirect Incomes", insertGroup(conn, "Indirect Incomes", null, AccountNature.INCOME, true, false, 13));
        ids.put("Direct Expenses", insertGroup(conn, "Direct Expenses", null, AccountNature.EXPENSE, true, true, 14));
        ids.put("Indirect Expenses", insertGroup(conn, "Indirect Expenses", null, AccountNature.EXPENSE, true, false, 15));

        // 13 Standard Sub-Groups
        ids.put("Reserves & Surplus", insertGroup(conn, "Reserves & Surplus", ids.get("Capital Account"), AccountNature.LIABILITY, false, false, 16));
        ids.put("Bank OD A/c", insertGroup(conn, "Bank OD A/c", ids.get("Loans (Liability)"), AccountNature.LIABILITY, false, false, 17));
        ids.put("Secured Loans", insertGroup(conn, "Secured Loans", ids.get("Loans (Liability)"), AccountNature.LIABILITY, false, false, 18));
        ids.put("Unsecured Loans", insertGroup(conn, "Unsecured Loans", ids.get("Loans (Liability)"), AccountNature.LIABILITY, false, false, 19));
        ids.put("Duties & Taxes", insertGroup(conn, "Duties & Taxes", ids.get("Current Liabilities"), AccountNature.LIABILITY, false, false, 20));
        ids.put("Provisions", insertGroup(conn, "Provisions", ids.get("Current Liabilities"), AccountNature.LIABILITY, false, false, 21));
        ids.put("Sundry Creditors", insertGroup(conn, "Sundry Creditors", ids.get("Current Liabilities"), AccountNature.LIABILITY, false, false, 22));
        ids.put("Stock-in-Hand", insertGroup(conn, "Stock-in-Hand", ids.get("Current Assets"), AccountNature.ASSET, false, true, 23));
        ids.put("Deposits (Asset)", insertGroup(conn, "Deposits (Asset)", ids.get("Current Assets"), AccountNature.ASSET, false, false, 24));
        ids.put("Loans & Advances (Asset)", insertGroup(conn, "Loans & Advances (Asset)", ids.get("Current Assets"), AccountNature.ASSET, false, false, 25));
        ids.put("Sundry Debtors", insertGroup(conn, "Sundry Debtors", ids.get("Current Assets"), AccountNature.ASSET, false, false, 26));
        ids.put("Cash-in-Hand", insertGroup(conn, "Cash-in-Hand", ids.get("Current Assets"), AccountNature.ASSET, false, false, 27));
        ids.put("Bank Accounts", insertGroup(conn, "Bank Accounts", ids.get("Current Assets"), AccountNature.ASSET, false, false, 28));

        return ids;
    }

    private long insertGroup(
            Connection conn,
            String name,
            Long parentId,
            AccountNature nature,
            boolean isPrimary,
            boolean affectsGrossProfit,
            int sortOrder
    ) throws SQLException {
        String sql = """
                INSERT INTO account_groups (name, parent_id, nature, is_primary, affects_gross_profit, sort_order, is_system_default)
                VALUES (?, ?, ?, ?, ?, ?, 1)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            if (parentId != null) {
                ps.setLong(2, parentId);
            } else {
                ps.setNull(2, java.sql.Types.INTEGER);
            }
            ps.setString(3, nature.name());
            ps.setInt(4, isPrimary ? 1 : 0);
            ps.setInt(5, affectsGrossProfit ? 1 : 0);
            ps.setInt(6, sortOrder);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
                throw new SQLException("Failed to retrieve generated id for account group: " + name);
            }
        }
    }

    private void seedDefaultLedgers(Connection conn, Map<String, Long> groupIds) throws SQLException {
        String sql = """
                INSERT INTO ledgers (name, group_id, opening_balance, opening_balance_type,
                                     current_balance, current_balance_type, is_system_default)
                VALUES (?, ?, '0.0000', ?, '0.0000', ?, 1)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, "Cash");
            ps.setLong(2, groupIds.get("Cash-in-Hand"));
            ps.setString(3, "DR");
            ps.setString(4, "DR");
            ps.executeUpdate();

            ps.setString(1, "Profit & Loss A/c");
            ps.setLong(2, groupIds.get("Capital Account"));
            ps.setString(3, "CR");
            ps.setString(4, "CR");
            ps.executeUpdate();
        }
    }

    private void seedDefaultVoucherTypes(Connection conn) throws SQLException {
        String sql = """
                INSERT INTO voucher_types (name, parent_type, numbering_method, starting_number, next_number, is_system_default)
                VALUES (?, ?, 'AUTOMATIC', 1, 1, 1)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (VoucherParentType type : VoucherParentType.values()) {
                ps.setString(1, type.getDisplayName());
                ps.setString(2, type.name());
                ps.executeUpdate();
            }
        }
    }

    private void seedDefaultInventoryMasters(Connection conn) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO stock_groups (name, parent_id, should_quantities_be_added, is_system_default) VALUES ('Primary', NULL, 1, 1)")) {
            ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO godowns (name, is_primary) VALUES ('Main Location', 1)")) {
            ps.executeUpdate();
        }
        String unitSql = "INSERT OR IGNORE INTO units_of_measure (symbol, formal_name, uqc_code, decimal_places) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(unitSql)) {
            insertUnit(ps, "Nos", "Numbers", "NOS", 0);
            insertUnit(ps, "Pcs", "Pieces", "PCS", 0);
            insertUnit(ps, "Kg", "Kilograms", "KGS", 3);
            insertUnit(ps, "Box", "Boxes", "BOX", 0);
        }
    }

    private void insertUnit(PreparedStatement ps, String symbol, String formal, String uqc, int decimals) throws SQLException {
        ps.setString(1, symbol);
        ps.setString(2, formal);
        ps.setString(3, uqc);
        ps.setInt(4, decimals);
        ps.executeUpdate();
    }
}

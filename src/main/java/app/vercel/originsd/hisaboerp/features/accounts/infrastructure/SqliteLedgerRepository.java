package app.vercel.originsd.hisaboerp.features.accounts.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerCommandRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * SQLite JDBC implementation of both LedgerQueryRepository and LedgerCommandRepository.
 */
public final class SqliteLedgerRepository implements LedgerQueryRepository, LedgerCommandRepository {

    private static final String BASE_SELECT = """
            SELECT l.id, l.name, l.alias, l.group_id, g.name AS group_name,
                   l.opening_balance, l.opening_balance_type,
                   l.current_balance, l.current_balance_type,
                   l.gstin, l.state_code, l.pan, l.registration_type,
                   l.credit_limit, l.credit_days,
                   l.bank_account_no, l.ifsc_code, l.bank_name,
                   l.is_system_default, l.is_active,
                   l.bill_wise_enabled, l.cost_centres_enabled,
                   l.state_name, l.address, l.phone, l.email,
                   l.bank_account_holder, l.bank_branch,
                   l.tax_type, l.tax_head, l.tax_rate,
                   l.gst_applicable, l.hsn_sac,
                   l.tds_deductible, l.tds_deductee_type, l.default_tds_section_id
             FROM ledgers l
            JOIN account_groups g ON g.id = l.group_id
            """;

    private final TransactionManager transactionManager;

    public SqliteLedgerRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager");
    }

    @Override
    public List<Ledger> findAllActive() {
        String sql = BASE_SELECT + " WHERE l.is_active = 1 ORDER BY l.name";
        return transactionManager.executeReadOnly(conn -> queryList(conn, sql, ps -> {}));
    }

    @Override
    public List<Ledger> searchByName(String query) {
        String sql = BASE_SELECT + " WHERE l.is_active = 1 AND (l.name LIKE ? OR l.alias LIKE ?) ORDER BY l.name";
        String pattern = "%" + (query == null ? "" : query.trim()) + "%";
        return transactionManager.executeReadOnly(conn -> queryList(conn, sql, ps -> {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
        }));
    }

    @Override
    public Optional<Ledger> findById(long id) {
        String sql = BASE_SELECT + " WHERE l.id = ?";
        return transactionManager.executeReadOnly(conn -> {
            List<Ledger> list = queryList(conn, sql, ps -> ps.setLong(1, id));
            return list.isEmpty() ? Optional.empty() : Optional.of(list.getFirst());
        });
    }

    @Override
    public Optional<Ledger> findByName(String name) {
        String sql = BASE_SELECT + " WHERE l.name = ? COLLATE NOCASE AND l.is_active = 1";
        return transactionManager.executeReadOnly(conn -> {
            List<Ledger> list = queryList(conn, sql, ps -> ps.setString(1, name));
            return list.isEmpty() ? Optional.empty() : Optional.of(list.getFirst());
        });
    }

    @Override
    public List<Ledger> findByGroupNames(List<String> groupNames) {
        if (groupNames == null || groupNames.isEmpty()) {
            return List.of();
        }
        String placeholders = groupNames.stream().map(g -> "?").collect(Collectors.joining(","));
        String sql = BASE_SELECT + " WHERE l.is_active = 1 AND g.name IN (" + placeholders + ") ORDER BY l.name";
        return transactionManager.executeReadOnly(conn -> queryList(conn, sql, ps -> {
            for (int i = 0; i < groupNames.size(); i++) {
                ps.setString(i + 1, groupNames.get(i));
            }
        }));
    }

    @Override
    public LedgerVoucherStats getPostedVoucherStats(long ledgerId) {
        // Query distinct voucher count and sum debits/credits using BigDecimal to avoid float drift
        String countSql = """
                SELECT COUNT(DISTINCT v.id)
                FROM voucher_entries ve
                JOIN vouchers v ON v.id = ve.voucher_id
                WHERE ve.ledger_id = ? AND v.status = 'POSTED' AND v.is_optional = 0
                """;
        String entriesSql = """
                SELECT ve.entry_type, ve.amount
                FROM voucher_entries ve
                JOIN vouchers v ON v.id = ve.voucher_id
                WHERE ve.ledger_id = ? AND v.status = 'POSTED' AND v.is_optional = 0
                """;
        return transactionManager.executeReadOnly(conn -> {
            int count = 0;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                ps.setLong(1, ledgerId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        count = rs.getInt(1);
                    }
                }
            }
            BigDecimal debits = MoneyUtils.ZERO;
            BigDecimal credits = MoneyUtils.ZERO;
            try (PreparedStatement ps = conn.prepareStatement(entriesSql)) {
                ps.setLong(1, ledgerId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        DrCr side = DrCr.valueOf(rs.getString("entry_type"));
                        BigDecimal amt = MoneyUtils.of(rs.getString("amount"));
                        if (side == DrCr.DR) {
                            debits = MoneyUtils.add(debits, amt);
                        } else {
                            credits = MoneyUtils.add(credits, amt);
                        }
                    }
                }
            }
            return new LedgerVoucherStats(count, debits, credits);
        });
    }

    @Override
    public SignedAmount getLedgerBalance(long ledgerId, LocalDate upToDate, Long excludeVoucherId) {
        return transactionManager.executeReadOnly(conn ->
                computeSignedBalance(conn, ledgerId, upToDate, excludeVoucherId));
    }

    private SignedAmount computeSignedBalance(
            Connection conn,
            long ledgerId,
            LocalDate upToDate,
            Long excludeVoucherId
    ) throws SQLException {
        String obSql = "SELECT opening_balance, opening_balance_type FROM ledgers WHERE id = ?";
        SignedAmount balance = SignedAmount.ZERO;
        try (PreparedStatement ps = conn.prepareStatement(obSql)) {
            ps.setLong(1, ledgerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return SignedAmount.ZERO;
                }
                balance = SignedAmount.of(
                        MoneyUtils.of(rs.getString("opening_balance")),
                        DrCr.valueOf(rs.getString("opening_balance_type"))
                );
            }
        }

        StringBuilder sql = new StringBuilder("""
                SELECT ve.entry_type, ve.amount
                FROM voucher_entries ve
                JOIN vouchers v ON v.id = ve.voucher_id
                WHERE ve.ledger_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                """);
        if (upToDate != null) {
            sql.append(" AND v.voucher_date <= ?");
        }
        if (excludeVoucherId != null) {
            sql.append(" AND v.id != ?");
        }

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setLong(idx++, ledgerId);
            if (upToDate != null) {
                ps.setString(idx++, upToDate.toString());
            }
            if (excludeVoucherId != null) {
                ps.setLong(idx, excludeVoucherId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    DrCr side = DrCr.valueOf(rs.getString("entry_type"));
                    BigDecimal amt = MoneyUtils.of(rs.getString("amount"));
                    balance = balance.add(SignedAmount.of(amt, side));
                }
            }
        }
        return balance;
    }

    @Override
    public Ledger create(Ledger ledger) {
        String sql = """
                INSERT INTO ledgers (name, alias, group_id, opening_balance, opening_balance_type,
                                     current_balance, current_balance_type, gstin, state_code, pan,
                                     registration_type, credit_limit, credit_days, bank_account_no,
                                     ifsc_code, bank_name, is_system_default, is_active,
                                     bill_wise_enabled, cost_centres_enabled,
                                     state_name, address, phone, email, bank_account_holder, bank_branch,
                                     tax_type, tax_head, tax_rate, gst_applicable, hsn_sac,
                                     tds_deductible, tds_deductee_type, default_tds_section_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, ledger.name().trim());
                ps.setString(2, ledger.alias());
                ps.setLong(3, ledger.groupId());
                ps.setString(4, MoneyUtils.toDbString(ledger.openingBalance()));
                ps.setString(5, ledger.openingBalanceType().name());
                ps.setString(6, MoneyUtils.toDbString(ledger.currentBalance()));
                ps.setString(7, ledger.currentBalanceType().name());
                ps.setString(8, ledger.gstin());
                ps.setString(9, ledger.stateCode());
                ps.setString(10, ledger.pan());
                ps.setString(11, ledger.registrationType().name());
                ps.setString(12, MoneyUtils.toDbString(ledger.creditLimit()));
                ps.setInt(13, ledger.creditDays());
                ps.setString(14, ledger.bankAccountNo());
                ps.setString(15, ledger.ifscCode());
                ps.setString(16, ledger.bankName());
                ps.setInt(17, ledger.systemDefault() ? 1 : 0);
                ps.setInt(18, ledger.billWiseEnabled() ? 1 : 0);
                ps.setInt(19, ledger.costCentresEnabled() ? 1 : 0);
                ps.setString(20, ledger.stateName());
                ps.setString(21, ledger.address());
                ps.setString(22, ledger.phone());
                ps.setString(23, ledger.email());
                ps.setString(24, ledger.bankAccountHolder());
                ps.setString(25, ledger.bankBranch());
                ps.setString(26, ledger.taxType());
                ps.setString(27, ledger.taxHead());
                ps.setString(28, MoneyUtils.toDbString(ledger.taxRate()));
                ps.setInt(29, ledger.gstApplicable() ? 1 : 0);
                ps.setString(30, ledger.hsnSac());
                ps.setInt(31, ledger.tdsDeductible() ? 1 : 0);
                ps.setString(32, ledger.tdsDeducteeType() == null ? "Company" : ledger.tdsDeducteeType());
                if (ledger.defaultTdsSectionId() != null) {
                    ps.setLong(33, ledger.defaultTdsSectionId());
                } else {
                    ps.setNull(33, Types.INTEGER);
                }
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    long id = keys.getLong(1);
                    return findById(id).orElseThrow();
                }
            }
        });
    }

    @Override
    public void update(Ledger ledger) {
        String sql = """
                UPDATE ledgers SET name = ?, alias = ?, group_id = ?,
                       opening_balance = ?, opening_balance_type = ?,
                       current_balance = ?, current_balance_type = ?,
                       gstin = ?, state_code = ?, pan = ?, registration_type = ?,
                       credit_limit = ?, credit_days = ?,
                       bank_account_no = ?, ifsc_code = ?, bank_name = ?,
                       bill_wise_enabled = ?, cost_centres_enabled = ?,
                       state_name = ?, address = ?, phone = ?, email = ?,
                       bank_account_holder = ?, bank_branch = ?,
                       tax_type = ?, tax_head = ?, tax_rate = ?,
                       gst_applicable = ?, hsn_sac = ?,
                       tds_deductible = ?, tds_deductee_type = ?, default_tds_section_id = ?,
                       updated_at = datetime('now')
                WHERE id = ?
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, ledger.name().trim());
                ps.setString(2, ledger.alias());
                ps.setLong(3, ledger.groupId());
                ps.setString(4, MoneyUtils.toDbString(ledger.openingBalance()));
                ps.setString(5, ledger.openingBalanceType().name());
                ps.setString(6, MoneyUtils.toDbString(ledger.currentBalance()));
                ps.setString(7, ledger.currentBalanceType().name());
                ps.setString(8, ledger.gstin());
                ps.setString(9, ledger.stateCode());
                ps.setString(10, ledger.pan());
                ps.setString(11, ledger.registrationType().name());
                ps.setString(12, MoneyUtils.toDbString(ledger.creditLimit()));
                ps.setInt(13, ledger.creditDays());
                ps.setString(14, ledger.bankAccountNo());
                ps.setString(15, ledger.ifscCode());
                ps.setString(16, ledger.bankName());
                ps.setInt(17, ledger.billWiseEnabled() ? 1 : 0);
                ps.setInt(18, ledger.costCentresEnabled() ? 1 : 0);
                ps.setString(19, ledger.stateName());
                ps.setString(20, ledger.address());
                ps.setString(21, ledger.phone());
                ps.setString(22, ledger.email());
                ps.setString(23, ledger.bankAccountHolder());
                ps.setString(24, ledger.bankBranch());
                ps.setString(25, ledger.taxType());
                ps.setString(26, ledger.taxHead());
                ps.setString(27, MoneyUtils.toDbString(ledger.taxRate()));
                ps.setInt(28, ledger.gstApplicable() ? 1 : 0);
                ps.setString(29, ledger.hsnSac());
                ps.setInt(30, ledger.tdsDeductible() ? 1 : 0);
                ps.setString(31, ledger.tdsDeducteeType() == null ? "Company" : ledger.tdsDeducteeType());
                if (ledger.defaultTdsSectionId() != null) {
                    ps.setLong(32, ledger.defaultTdsSectionId());
                } else {
                    ps.setNull(32, Types.INTEGER);
                }
                ps.setLong(33, ledger.id());
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void updateCurrentBalance(Connection conn, long ledgerId, BigDecimal newBalance, DrCr newType) throws SQLException {
        String sql = "UPDATE ledgers SET current_balance = ?, current_balance_type = ?, updated_at = datetime('now') WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, MoneyUtils.toDbString(newBalance));
            ps.setString(2, newType.name());
            ps.setLong(3, ledgerId);
            ps.executeUpdate();
        }
    }

    @Override
    public void recomputeCurrentBalance(Connection conn, long ledgerId) throws SQLException {
        String obSql = "SELECT opening_balance_type FROM ledgers WHERE id = ?";
        DrCr openingSide = DrCr.DR;
        try (PreparedStatement ps = conn.prepareStatement(obSql)) {
            ps.setLong(1, ledgerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return;
                }
                openingSide = DrCr.valueOf(rs.getString("opening_balance_type"));
            }
        }
        SignedAmount recomputed = computeSignedBalance(conn, ledgerId, null, null);
        updateCurrentBalance(conn, ledgerId, recomputed.magnitude(), recomputed.sideOrDefault(openingSide));
    }

    @Override
    public void softDelete(long ledgerId) {
        String sql = """
                UPDATE ledgers
                SET is_active = 0,
                    name = name || ' [deleted#' || id || ']',
                    updated_at = datetime('now')
                WHERE id = ? AND is_system_default = 0
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, ledgerId);
                ps.executeUpdate();
            }
        });
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<Ledger> queryList(Connection conn, String sql, StatementBinder binder) throws SQLException {
        List<Ledger> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    private Ledger mapRow(ResultSet rs) throws SQLException {
        return new Ledger(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("alias"),
                rs.getLong("group_id"),
                rs.getString("group_name"),
                MoneyUtils.of(rs.getString("opening_balance")),
                DrCr.valueOf(rs.getString("opening_balance_type")),
                MoneyUtils.of(rs.getString("current_balance")),
                DrCr.valueOf(rs.getString("current_balance_type")),
                rs.getString("gstin"),
                rs.getString("state_code"),
                rs.getString("pan"),
                GstRegistrationType.fromString(rs.getString("registration_type")),
                MoneyUtils.of(rs.getString("credit_limit")),
                rs.getInt("credit_days"),
                rs.getString("bank_account_no"),
                rs.getString("ifsc_code"),
                rs.getString("bank_name"),
                rs.getInt("is_system_default") == 1,
                rs.getInt("is_active") == 1,
                rs.getInt("bill_wise_enabled") == 1,
                rs.getInt("cost_centres_enabled") == 1,
                rs.getString("state_name"),
                rs.getString("address"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getString("bank_account_holder"),
                rs.getString("bank_branch"),
                rs.getString("tax_type"),
                rs.getString("tax_head"),
                MoneyUtils.of(rs.getString("tax_rate")),
                rs.getInt("gst_applicable") == 1,
                rs.getString("hsn_sac"),
                rs.getInt("tds_deductible") == 1,
                rs.getString("tds_deductee_type"),
                rs.getObject("default_tds_section_id") == null ? null : rs.getLong("default_tds_section_id")
        );
    }
}

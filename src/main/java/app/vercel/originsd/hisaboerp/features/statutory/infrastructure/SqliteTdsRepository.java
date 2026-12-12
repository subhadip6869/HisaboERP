package app.vercel.originsd.hisaboerp.features.statutory.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.statutory.domain.TdsSection;
import app.vercel.originsd.hisaboerp.features.statutory.domain.VoucherTdsEntry;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class SqliteTdsRepository {

    private final TransactionManager transactionManager;

    public SqliteTdsRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    public List<TdsSection> listActiveSections() {
        return transactionManager.executeReadOnly(conn -> {
            List<TdsSection> list = new ArrayList<>();
            String sql = """
                    SELECT id, section_code, description, rate_individual, rate_other, threshold_limit, is_active
                    FROM tds_sections WHERE is_active = 1 ORDER BY section_code
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSection(rs));
                }
            }
            return list;
        });
    }

    public Optional<TdsSection> findSectionById(long id) {
        return transactionManager.executeReadOnly(conn -> {
            String sql = """
                    SELECT id, section_code, description, rate_individual, rate_other, threshold_limit, is_active
                    FROM tds_sections WHERE id = ?
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapSection(rs)) : Optional.empty();
                }
            }
        });
    }

    public void replaceVoucherTdsEntries(Connection conn, long voucherId, List<VoucherTdsEntry> entries) {
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM voucher_tds_entries WHERE voucher_id = ?")) {
            del.setLong(1, voucherId);
            del.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to clear voucher TDS entries: " + ex.getMessage(), ex);
        }

        if (entries == null || entries.isEmpty()) {
            return;
        }
        String ins = """
                INSERT INTO voucher_tds_entries
                    (voucher_id, party_ledger_id, tds_ledger_id, tds_section_id, section_code,
                     party_pan, gross_amount, applied_rate, tds_amount, pan_missing_206aa, challan_paid)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            for (VoucherTdsEntry e : entries) {
                ps.setLong(1, voucherId);
                ps.setLong(2, e.partyLedgerId());
                ps.setLong(3, e.tdsLedgerId());
                ps.setLong(4, e.tdsSectionId());
                ps.setString(5, e.sectionCode());
                ps.setString(6, e.partyPan());
                ps.setString(7, MoneyUtils.scaleInternal(e.grossAmount()).toPlainString());
                ps.setString(8, MoneyUtils.scaleInternal(e.appliedRate()).toPlainString());
                ps.setString(9, MoneyUtils.scaleInternal(e.tdsAmount()).toPlainString());
                ps.setInt(10, e.panMissing206aa() ? 1 : 0);
                ps.setInt(11, e.challanPaid() ? 1 : 0);
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to save voucher TDS entries: " + ex.getMessage(), ex);
        }
    }

    public List<VoucherTdsEntry> findByVoucherId(long voucherId) {
        return transactionManager.executeReadOnly(conn -> {
            List<VoucherTdsEntry> list = new ArrayList<>();
            String sql = """
                    SELECT id, voucher_id, party_ledger_id, tds_ledger_id, tds_section_id, section_code,
                           party_pan, gross_amount, applied_rate, tds_amount, pan_missing_206aa, challan_paid
                    FROM voucher_tds_entries WHERE voucher_id = ? ORDER BY id
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, voucherId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new VoucherTdsEntry(
                                rs.getLong("id"),
                                rs.getLong("voucher_id"),
                                rs.getLong("party_ledger_id"),
                                rs.getLong("tds_ledger_id"),
                                rs.getLong("tds_section_id"),
                                rs.getString("section_code"),
                                rs.getString("party_pan"),
                                new BigDecimal(rs.getString("gross_amount")),
                                new BigDecimal(rs.getString("applied_rate")),
                                new BigDecimal(rs.getString("tds_amount")),
                                rs.getInt("pan_missing_206aa") == 1,
                                rs.getInt("challan_paid") == 1
                        ));
                    }
                }
            }
            return list;
        });
    }

    private static TdsSection mapSection(ResultSet rs) throws SQLException {
        return new TdsSection(
                rs.getLong("id"),
                rs.getString("section_code"),
                rs.getString("description"),
                new BigDecimal(rs.getString("rate_individual")),
                new BigDecimal(rs.getString("rate_other")),
                new BigDecimal(rs.getString("threshold_limit")),
                rs.getInt("is_active") == 1
        );
    }
}

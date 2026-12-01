package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherCommandRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite JDBC implementation of VoucherQueryRepository and VoucherCommandRepository.
 */
public final class SqliteVoucherRepository implements VoucherQueryRepository, VoucherCommandRepository {

    private final TransactionManager transactionManager;

    public SqliteVoucherRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public long resolveVoucherTypeId(VoucherParentType parentType) {
        String sql = "SELECT id FROM voucher_types WHERE parent_type = ? ORDER BY id LIMIT 1";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, parentType.name());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                    throw new IllegalStateException("Voucher type not seeded: " + parentType);
                }
            }
        });
    }

    @Override
    public String allocateNextVoucherNumber(Connection conn, long voucherTypeId) throws SQLException {
        String selectSql = "SELECT prefix, suffix, next_number FROM voucher_types WHERE id = ?";
        String prefix = "";
        String suffix = "";
        int nextNum = 1;
        try (PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setLong(1, voucherTypeId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    prefix = rs.getString("prefix") == null ? "" : rs.getString("prefix");
                    suffix = rs.getString("suffix") == null ? "" : rs.getString("suffix");
                    nextNum = rs.getInt("next_number");
                }
            }
        }
        try (PreparedStatement upd = conn.prepareStatement("UPDATE voucher_types SET next_number = ? WHERE id = ?")) {
            upd.setInt(1, nextNum + 1);
            upd.setLong(2, voucherTypeId);
            upd.executeUpdate();
        }
        return prefix + nextNum + suffix;
    }

    @Override
    public Voucher insert(Connection conn, Voucher voucher) throws SQLException {
        String headerSql = """
                INSERT INTO vouchers (
                    voucher_number, voucher_type_id, voucher_type_code, voucher_date, effective_date,
                    reference_no, reference_date, party_ledger_id, narration, total_amount,
                    status, is_optional, place_of_supply_state_code
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        long voucherId;
        try (PreparedStatement ps = conn.prepareStatement(headerSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, voucher.voucherNumber());
            ps.setLong(2, voucher.voucherTypeId());
            ps.setString(3, voucher.voucherTypeCode().name());
            ps.setString(4, voucher.voucherDate().toString());
            ps.setString(5, voucher.effectiveDate().toString());
            ps.setString(6, voucher.referenceNo());
            ps.setString(7, voucher.referenceDate() == null ? null : voucher.referenceDate().toString());
            if (voucher.partyLedgerId() != null) {
                ps.setLong(8, voucher.partyLedgerId());
            } else {
                ps.setNull(8, java.sql.Types.INTEGER);
            }
            ps.setString(9, voucher.narration());
            ps.setString(10, MoneyUtils.toDbString(voucher.totalAmount()));
            ps.setString(11, voucher.status().name());
            ps.setInt(12, voucher.optional() ? 1 : 0);
            ps.setString(13, voucher.placeOfSupplyStateCode());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                voucherId = keys.getLong(1);
            }
        }

        insertLines(conn, voucherId, voucher);
        return findByIdInternal(conn, voucherId).orElseThrow();
    }

    @Override
    public void update(Connection conn, Voucher voucher) throws SQLException {
        String updateHeaderSql = """
                UPDATE vouchers SET
                    voucher_date = ?, effective_date = ?, reference_no = ?, reference_date = ?,
                    party_ledger_id = ?, narration = ?, total_amount = ?, status = ?,
                    cancelled_at = CASE WHEN ? = 'POSTED' THEN NULL ELSE cancelled_at END,
                    place_of_supply_state_code = ?, updated_at = datetime('now')
                WHERE id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(updateHeaderSql)) {
            ps.setString(1, voucher.voucherDate().toString());
            ps.setString(2, voucher.effectiveDate().toString());
            ps.setString(3, voucher.referenceNo());
            ps.setString(4, voucher.referenceDate() == null ? null : voucher.referenceDate().toString());
            if (voucher.partyLedgerId() != null) {
                ps.setLong(5, voucher.partyLedgerId());
            } else {
                ps.setNull(5, java.sql.Types.INTEGER);
            }
            ps.setString(6, voucher.narration());
            ps.setString(7, MoneyUtils.toDbString(voucher.totalAmount()));
            ps.setString(8, voucher.status().name());
            ps.setString(9, voucher.status().name());
            ps.setString(10, voucher.placeOfSupplyStateCode());
            ps.setLong(11, voucher.id());
            ps.executeUpdate();
        }
        try (PreparedStatement delEntries = conn.prepareStatement("DELETE FROM voucher_entries WHERE voucher_id = ?")) {
            delEntries.setLong(1, voucher.id());
            delEntries.executeUpdate();
        }
        try (PreparedStatement delInv = conn.prepareStatement("DELETE FROM voucher_inventory_entries WHERE voucher_id = ?")) {
            delInv.setLong(1, voucher.id());
            delInv.executeUpdate();
        }
        insertLines(conn, voucher.id(), voucher);
    }

    private void insertLines(Connection conn, long voucherId, Voucher voucher) throws SQLException {
        String entrySql = """
                INSERT INTO voucher_entries (
                    voucher_id, line_no, ledger_id, entry_type, amount,
                    cost_centre_id, narration, instrument_no, instrument_date
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(entrySql)) {
            for (int i = 0; i < voucher.entries().size(); i++) {
                VoucherEntry e = voucher.entries().get(i);
                ps.setLong(1, voucherId);
                ps.setInt(2, i + 1);
                ps.setLong(3, e.ledgerId());
                ps.setString(4, e.entryType().name());
                ps.setString(5, MoneyUtils.toDbString(e.amount()));
                if (e.costCentreId() != null) {
                    ps.setLong(6, e.costCentreId());
                } else {
                    ps.setNull(6, java.sql.Types.INTEGER);
                }
                ps.setString(7, e.narration());
                ps.setString(8, e.instrumentNo());
                ps.setString(9, e.instrumentDate() == null ? null : e.instrumentDate().toString());
                ps.executeUpdate();
            }
        }

        String invSql = """
                INSERT INTO voucher_inventory_entries (
                    voucher_id, line_no, stock_item_id, godown_id, movement_type,
                    quantity, rate, discount_percent, amount, hsn_sac_code,
                    gst_rate, cgst_amount, sgst_amount, igst_amount
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(invSql)) {
            for (int i = 0; i < voucher.inventoryEntries().size(); i++) {
                VoucherInventoryEntry inv = voucher.inventoryEntries().get(i);
                ps.setLong(1, voucherId);
                ps.setInt(2, i + 1);
                ps.setLong(3, inv.stockItemId());
                if (inv.godownId() != null) {
                    ps.setLong(4, inv.godownId());
                } else {
                    ps.setNull(4, java.sql.Types.INTEGER);
                }
                ps.setString(5, inv.movementType().name());
                ps.setString(6, MoneyUtils.toDbString(inv.quantity()));
                ps.setString(7, MoneyUtils.toDbString(inv.rate()));
                ps.setString(8, MoneyUtils.toDbString(inv.discountPercent()));
                ps.setString(9, MoneyUtils.toDbString(inv.amount()));
                ps.setString(10, inv.hsnSacCode());
                ps.setString(11, MoneyUtils.toDbString(inv.gstRate()));
                ps.setString(12, MoneyUtils.toDbString(inv.cgstAmount()));
                ps.setString(13, MoneyUtils.toDbString(inv.sgstAmount()));
                ps.setString(14, MoneyUtils.toDbString(inv.igstAmount()));
                ps.executeUpdate();
            }
        }
    }

    @Override
    public void markCancelled(Connection conn, long voucherId) throws SQLException {
        String sql = "UPDATE vouchers SET status = 'CANCELLED', cancelled_at = datetime('now'), updated_at = datetime('now') WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            ps.executeUpdate();
        }
    }

    @Override
    public Optional<Voucher> findById(long id) {
        return transactionManager.executeReadOnly(conn -> findByIdInternal(conn, id));
    }

    @Override
    public List<Voucher> findByDateRange(LocalDate from, LocalDate to) {
        String sql = """
                SELECT v.id, v.voucher_number, v.voucher_type_id, v.voucher_type_code,
                       v.voucher_date, v.effective_date, v.reference_no, v.reference_date,
                       v.party_ledger_id, l.name AS party_name, v.narration, v.total_amount,
                       v.status, v.is_optional, v.place_of_supply_state_code
                FROM vouchers v
                LEFT JOIN ledgers l ON l.id = v.party_ledger_id
                WHERE v.voucher_date >= ? AND v.voucher_date <= ?
                ORDER BY v.voucher_date DESC, v.id DESC
                """;
        return transactionManager.executeReadOnly(conn -> {
            List<Voucher> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, from.toString());
                ps.setString(2, to.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapHeader(conn, rs));
                    }
                }
            }
            return list;
        });
    }

    @Override
    public List<Voucher> findRecent(int limit) {
        String sql = """
                SELECT v.id, v.voucher_number, v.voucher_type_id, v.voucher_type_code,
                       v.voucher_date, v.effective_date, v.reference_no, v.reference_date,
                       v.party_ledger_id, l.name AS party_name, v.narration, v.total_amount,
                       v.status, v.is_optional, v.place_of_supply_state_code
                FROM vouchers v
                LEFT JOIN ledgers l ON l.id = v.party_ledger_id
                ORDER BY v.id DESC
                LIMIT ?
                """;
        return transactionManager.executeReadOnly(conn -> {
            List<Voucher> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(mapHeader(conn, rs));
                    }
                }
            }
            return list;
        });
    }

    private Optional<Voucher> findByIdInternal(Connection conn, long id) throws SQLException {
        String sql = """
                SELECT v.id, v.voucher_number, v.voucher_type_id, v.voucher_type_code,
                       v.voucher_date, v.effective_date, v.reference_no, v.reference_date,
                       v.party_ledger_id, l.name AS party_name, v.narration, v.total_amount,
                       v.status, v.is_optional, v.place_of_supply_state_code
                FROM vouchers v
                LEFT JOIN ledgers l ON l.id = v.party_ledger_id
                WHERE v.id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapHeader(conn, rs)) : Optional.empty();
            }
        }
    }

    private Voucher mapHeader(Connection conn, ResultSet rs) throws SQLException {
        long voucherId = rs.getLong("id");
        long partyRaw = rs.getLong("party_ledger_id");
        Long partyId = rs.wasNull() ? null : partyRaw;
        String refDateRaw = rs.getString("reference_date");

        return new Voucher(
                voucherId,
                rs.getString("voucher_number"),
                rs.getLong("voucher_type_id"),
                VoucherParentType.valueOf(rs.getString("voucher_type_code")),
                LocalDate.parse(rs.getString("voucher_date")),
                LocalDate.parse(rs.getString("effective_date")),
                rs.getString("reference_no"),
                refDateRaw == null ? null : LocalDate.parse(refDateRaw),
                partyId,
                rs.getString("party_name"),
                rs.getString("narration"),
                MoneyUtils.of(rs.getString("total_amount")),
                VoucherStatus.valueOf(rs.getString("status")),
                rs.getInt("is_optional") == 1,
                rs.getString("place_of_supply_state_code"),
                loadEntries(conn, voucherId),
                loadInventoryEntries(conn, voucherId)
        );
    }

    private List<VoucherEntry> loadEntries(Connection conn, long voucherId) throws SQLException {
        String sql = """
                SELECT ve.id, ve.line_no, ve.ledger_id, l.name AS ledger_name,
                       ve.entry_type, ve.amount, ve.cost_centre_id, ve.narration,
                       ve.instrument_no, ve.instrument_date
                FROM voucher_entries ve
                JOIN ledgers l ON l.id = ve.ledger_id
                WHERE ve.voucher_id = ?
                ORDER BY ve.line_no
                """;
        List<VoucherEntry> entries = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long ccRaw = rs.getLong("cost_centre_id");
                    Long ccId = rs.wasNull() ? null : ccRaw;
                    String instDate = rs.getString("instrument_date");
                    entries.add(new VoucherEntry(
                            rs.getLong("id"),
                            rs.getInt("line_no"),
                            rs.getLong("ledger_id"),
                            rs.getString("ledger_name"),
                            DrCr.valueOf(rs.getString("entry_type")),
                            MoneyUtils.of(rs.getString("amount")),
                            ccId,
                            rs.getString("narration"),
                            rs.getString("instrument_no"),
                            instDate == null ? null : LocalDate.parse(instDate)
                    ));
                }
            }
        }
        return entries;
    }

    private List<VoucherInventoryEntry> loadInventoryEntries(Connection conn, long voucherId) throws SQLException {
        String sql = """
                SELECT vie.id, vie.line_no, vie.stock_item_id, si.name AS item_name,
                       vie.godown_id, vie.movement_type, vie.quantity, vie.rate,
                       vie.discount_percent, vie.amount, vie.hsn_sac_code,
                       vie.gst_rate, vie.cgst_amount, vie.sgst_amount, vie.igst_amount
                FROM voucher_inventory_entries vie
                JOIN stock_items si ON si.id = vie.stock_item_id
                WHERE vie.voucher_id = ?
                ORDER BY vie.line_no
                """;
        List<VoucherInventoryEntry> items = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long godownRaw = rs.getLong("godown_id");
                    Long godownId = rs.wasNull() ? null : godownRaw;
                    items.add(new VoucherInventoryEntry(
                            rs.getLong("id"),
                            rs.getInt("line_no"),
                            rs.getLong("stock_item_id"),
                            rs.getString("item_name"),
                            godownId,
                            VoucherInventoryEntry.MovementType.valueOf(rs.getString("movement_type")),
                            MoneyUtils.of(rs.getString("quantity")),
                            MoneyUtils.of(rs.getString("rate")),
                            MoneyUtils.of(rs.getString("discount_percent")),
                            MoneyUtils.of(rs.getString("amount")),
                            rs.getString("hsn_sac_code"),
                            MoneyUtils.of(rs.getString("gst_rate")),
                            MoneyUtils.of(rs.getString("cgst_amount")),
                            MoneyUtils.of(rs.getString("sgst_amount")),
                            MoneyUtils.of(rs.getString("igst_amount"))
                    ));
                }
            }
        }
        return items;
    }
}

package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.VoucherTdsEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankTransactionType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherCommandRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite JDBC implementation of VoucherQueryRepository and VoucherCommandRepository.
 * Atomically persists and hydrates voucher headers, accounting entries, inventory movements,
 * invoice item/service/charge lines, bill allocations, and bank allocations.
 */
public final class SqliteVoucherRepository implements VoucherQueryRepository, VoucherCommandRepository {

    private static final String HEADER_SELECT = """
            SELECT v.id, v.voucher_number, v.voucher_type_id, v.voucher_type_code,
                   v.voucher_date, v.effective_date, v.reference_no, v.reference_date,
                   v.party_ledger_id, l.name AS party_name, v.narration, v.total_amount,
                   v.status, v.is_optional, v.place_of_supply_state_code,
                   v.entry_mode, v.original_invoice_no, v.original_invoice_date,
                   v.note_reason, v.statutory_adjustment_reason, v.dispatch_details
            FROM vouchers v
            LEFT JOIN ledgers l ON l.id = v.party_ledger_id
            """;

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
                    status, is_optional, place_of_supply_state_code,
                    entry_mode, original_invoice_no, original_invoice_date,
                    note_reason, statutory_adjustment_reason, dispatch_details
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                ps.setNull(8, Types.INTEGER);
            }
            ps.setString(9, voucher.narration());
            ps.setString(10, MoneyUtils.toDbString(voucher.totalAmount()));
            ps.setString(11, voucher.status().name());
            ps.setInt(12, voucher.optional() ? 1 : 0);
            ps.setString(13, voucher.placeOfSupplyStateCode());
            ps.setString(14, voucher.entryMode() == null ? null : voucher.entryMode().name());
            ps.setString(15, voucher.originalInvoiceNo());
            ps.setString(16, voucher.originalInvoiceDate() == null ? null : voucher.originalInvoiceDate().toString());
            ps.setString(17, voucher.noteReason());
            ps.setString(18, voucher.statutoryAdjustmentReason());
            ps.setString(19, voucher.dispatchDetails());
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
                    place_of_supply_state_code = ?,
                    entry_mode = ?, original_invoice_no = ?, original_invoice_date = ?,
                    note_reason = ?, statutory_adjustment_reason = ?, dispatch_details = ?,
                    updated_at = datetime('now')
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
                ps.setNull(5, Types.INTEGER);
            }
            ps.setString(6, voucher.narration());
            ps.setString(7, MoneyUtils.toDbString(voucher.totalAmount()));
            ps.setString(8, voucher.status().name());
            ps.setString(9, voucher.status().name());
            ps.setString(10, voucher.placeOfSupplyStateCode());
            ps.setString(11, voucher.entryMode() == null ? null : voucher.entryMode().name());
            ps.setString(12, voucher.originalInvoiceNo());
            ps.setString(13, voucher.originalInvoiceDate() == null ? null : voucher.originalInvoiceDate().toString());
            ps.setString(14, voucher.noteReason());
            ps.setString(15, voucher.statutoryAdjustmentReason());
            ps.setString(16, voucher.dispatchDetails());
            ps.setLong(17, voucher.id());
            ps.executeUpdate();
        }
        deleteChildRows(conn, voucher.id());
        insertLines(conn, voucher.id(), voucher);
    }

    private void deleteChildRows(Connection conn, long voucherId) throws SQLException {
        for (String table : List.of("voucher_cost_centre_allocations", "voucher_tds_entries",
                "bill_allocations", "bank_allocations", "voucher_item_lines",
                "voucher_entries", "voucher_inventory_entries")) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + table + " WHERE voucher_id = ?")) {
                ps.setLong(1, voucherId);
                ps.executeUpdate();
            }
        }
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
                    ps.setNull(6, Types.INTEGER);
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
                    ps.setNull(4, Types.INTEGER);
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

        String itemLineSql = """
                INSERT INTO voucher_item_lines (
                    voucher_id, line_no, line_kind, stock_item_id, item_name,
                    ledger_id, godown_id, hsn_sac_code, quantity, unit_symbol,
                    rate, discount_percent, taxable_amount, gst_rate,
                    cgst_amount, sgst_amount, igst_amount, cess_amount, total_amount,
                    billed_unit_id, billed_qty, base_qty
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(itemLineSql)) {
            for (int i = 0; i < voucher.itemLines().size(); i++) {
                VoucherItemLine il = voucher.itemLines().get(i);
                ps.setLong(1, voucherId);
                ps.setInt(2, i + 1);
                ps.setString(3, il.lineKind().name());
                setNullableLong(ps, 4, il.stockItemId());
                ps.setString(5, il.itemName());
                setNullableLong(ps, 6, il.ledgerId());
                setNullableLong(ps, 7, il.godownId());
                ps.setString(8, il.hsnSacCode());
                ps.setString(9, MoneyUtils.toDbString(il.quantity()));
                ps.setString(10, il.unitSymbol());
                ps.setString(11, MoneyUtils.toDbString(il.rate()));
                ps.setString(12, MoneyUtils.toDbString(il.discountPercent()));
                ps.setString(13, MoneyUtils.toDbString(il.taxableAmount()));
                ps.setString(14, MoneyUtils.toDbString(il.gstRate()));
                ps.setString(15, MoneyUtils.toDbString(il.cgstAmount()));
                ps.setString(16, MoneyUtils.toDbString(il.sgstAmount()));
                ps.setString(17, MoneyUtils.toDbString(il.igstAmount()));
                ps.setString(18, MoneyUtils.toDbString(il.cessAmount()));
                ps.setString(19, MoneyUtils.toDbString(il.totalAmount()));
                setNullableLong(ps, 20, il.billedUnitId());
                ps.setString(21, MoneyUtils.toDbString(il.billedQty()));
                ps.setString(22, MoneyUtils.toDbString(il.baseQty()));
                ps.executeUpdate();
            }
        }

        String billSql = """
                INSERT INTO bill_allocations (
                    voucher_id, voucher_entry_id, ledger_id, ref_type, bill_name,
                    bill_date, due_date, dr_cr, amount, settled_against_bill_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(billSql)) {
            for (BillAllocation ba : voucher.billAllocations()) {
                ps.setLong(1, voucherId);
                setNullableLong(ps, 2, ba.voucherEntryId());
                ps.setLong(3, ba.ledgerId());
                ps.setString(4, ba.refType().name());
                ps.setString(5, ba.billName());
                ps.setString(6, ba.billDate() == null ? null : ba.billDate().toString());
                ps.setString(7, ba.dueDate() == null ? null : ba.dueDate().toString());
                ps.setString(8, ba.drCr().name());
                ps.setString(9, MoneyUtils.toDbString(ba.amount()));
                setNullableLong(ps, 10, ba.settledAgainstBillId());
                ps.executeUpdate();
            }
        }

        String bankSql = """
                INSERT INTO bank_allocations (
                    voucher_id, voucher_entry_id, bank_ledger_id, transaction_type,
                    instrument_no, instrument_date, favouring_name, bank_name,
                    branch_name, utr_no, amount, denomination_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(bankSql)) {
            for (BankAllocation bk : voucher.bankAllocations()) {
                ps.setLong(1, voucherId);
                setNullableLong(ps, 2, bk.voucherEntryId());
                ps.setLong(3, bk.bankLedgerId());
                ps.setString(4, bk.transactionType().name());
                ps.setString(5, bk.instrumentNo());
                ps.setString(6, bk.instrumentDate() == null ? null : bk.instrumentDate().toString());
                ps.setString(7, bk.favouringName());
                ps.setString(8, bk.bankName());
                ps.setString(9, bk.branchName());
                ps.setString(10, bk.utrNo());
                ps.setString(11, MoneyUtils.toDbString(bk.amount()));
                ps.setString(12, bk.denominationJson());
                ps.executeUpdate();
            }
        }

        if (!voucher.costCentreAllocations().isEmpty()) {
            String ccSql = """
                    INSERT INTO voucher_cost_centre_allocations
                        (voucher_id, voucher_entry_id, ledger_id, cost_centre_id, entry_type, amount)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = conn.prepareStatement(ccSql)) {
                for (CostCentreAllocation a : voucher.costCentreAllocations()) {
                    ps.setLong(1, voucherId);
                    setNullableLong(ps, 2, a.voucherEntryId());
                    ps.setLong(3, a.ledgerId());
                    ps.setLong(4, a.costCentreId());
                    ps.setString(5, a.entryType().name());
                    ps.setString(6, MoneyUtils.toDbString(a.amount()));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        if (!voucher.tdsEntries().isEmpty()) {
            String tdsSql = """
                    INSERT INTO voucher_tds_entries
                        (voucher_id, party_ledger_id, tds_ledger_id, tds_section_id, section_code,
                         party_pan, gross_amount, applied_rate, tds_amount, pan_missing_206aa, challan_paid)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            try (PreparedStatement ps = conn.prepareStatement(tdsSql)) {
                for (VoucherTdsEntry t : voucher.tdsEntries()) {
                    ps.setLong(1, voucherId);
                    ps.setLong(2, t.partyLedgerId());
                    ps.setLong(3, t.tdsLedgerId());
                    ps.setLong(4, t.tdsSectionId());
                    ps.setString(5, t.sectionCode());
                    ps.setString(6, t.partyPan());
                    ps.setString(7, MoneyUtils.toDbString(t.grossAmount()));
                    ps.setString(8, MoneyUtils.toDbString(t.appliedRate()));
                    ps.setString(9, MoneyUtils.toDbString(t.tdsAmount()));
                    ps.setInt(10, t.panMissing206aa() ? 1 : 0);
                    ps.setInt(11, t.challanPaid() ? 1 : 0);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private static void setNullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value != null && value > 0) {
            ps.setLong(index, value);
        } else {
            ps.setNull(index, Types.INTEGER);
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
        String sql = HEADER_SELECT
                + " WHERE v.voucher_date >= ? AND v.voucher_date <= ? ORDER BY v.voucher_date DESC, v.id DESC";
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
        String sql = HEADER_SELECT + " ORDER BY v.id DESC LIMIT ?";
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

    @Override
    public List<PendingBill> findPendingBillsByLedger(long ledgerId, Long excludeVoucherId) {
        String sql = """
                SELECT ba.id, ba.voucher_id, ba.ledger_id, ba.ref_type, ba.bill_name,
                       ba.bill_date, ba.due_date, ba.dr_cr, ba.amount, ba.settled_against_bill_id
                FROM bill_allocations ba
                JOIN vouchers v ON v.id = ba.voucher_id
                WHERE ba.ledger_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                  AND (? IS NULL OR v.id != ?)
                ORDER BY ba.bill_date, ba.id
                """;
        return transactionManager.executeReadOnly(conn -> {
            List<BillAllocation> all = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, ledgerId);
                if (excludeVoucherId == null) {
                    ps.setNull(2, java.sql.Types.INTEGER);
                    ps.setNull(3, java.sql.Types.INTEGER);
                } else {
                    ps.setLong(2, excludeVoucherId);
                    ps.setLong(3, excludeVoucherId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long settledRaw = rs.getLong("settled_against_bill_id");
                        Long settledId = rs.wasNull() ? null : settledRaw;
                        String bDate = rs.getString("bill_date");
                        String dDate = rs.getString("due_date");
                        all.add(new BillAllocation(
                                rs.getLong("id"),
                                rs.getLong("voucher_id"),
                                null,
                                rs.getLong("ledger_id"),
                                null,
                                BillRefType.valueOf(rs.getString("ref_type")),
                                rs.getString("bill_name"),
                                bDate == null ? null : LocalDate.parse(bDate),
                                dDate == null ? null : LocalDate.parse(dDate),
                                DrCr.valueOf(rs.getString("dr_cr")),
                                MoneyUtils.of(rs.getString("amount")),
                                settledId
                        ));
                    }
                }
            }

            Map<Long, BigDecimal> settledById = new HashMap<>();
            Map<String, BigDecimal> settledByName = new HashMap<>();
            for (BillAllocation ba : all) {
                if (ba.refType() == BillRefType.AGAINST_REF) {
                    if (ba.settledAgainstBillId() != null) {
                        settledById.merge(ba.settledAgainstBillId(), ba.amount(), MoneyUtils::add);
                    } else {
                        String key = ba.billName().toLowerCase(Locale.ROOT);
                        settledByName.merge(key, ba.amount(), MoneyUtils::add);
                    }
                }
            }

            List<PendingBill> pending = new ArrayList<>();
            for (BillAllocation ba : all) {
                if (ba.refType() == BillRefType.NEW_REF || ba.refType() == BillRefType.ADVANCE) {
                    BigDecimal settled = settledById.getOrDefault(ba.id(), MoneyUtils.ZERO);
                    String key = ba.billName().toLowerCase(Locale.ROOT);
                    BigDecimal byName = settledByName.getOrDefault(key, MoneyUtils.ZERO);
                    BigDecimal appliedFromName = MoneyUtils.ZERO;
                    if (MoneyUtils.isPositive(byName)) {
                        BigDecimal remainingRoom = MoneyUtils.subtract(ba.amount(), settled);
                        appliedFromName = byName.min(remainingRoom.max(MoneyUtils.ZERO));
                        settledByName.put(key, MoneyUtils.subtract(byName, appliedFromName));
                    }
                    BigDecimal totalSettled = MoneyUtils.add(settled, appliedFromName);
                    BigDecimal rem = MoneyUtils.subtract(ba.amount(), totalSettled);
                    if (MoneyUtils.isPositive(rem)) {
                        pending.add(new PendingBill(
                                ba.id(), ba.voucherId(), ba.ledgerId(),
                                ba.billName(), ba.billDate(), ba.dueDate(),
                                ba.drCr(), ba.amount(), rem
                        ));
                    }
                }
            }
            return pending;
        });
    }

    @Override
    public Optional<BigDecimal> findLastItemRate(long stockItemId, VoucherParentType voucherType) {
        String sql = """
                SELECT vie.rate
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE vie.stock_item_id = ?
                  AND v.voucher_type_code = ?
                  AND v.status = 'POSTED'
                ORDER BY v.voucher_date DESC, vie.id DESC
                LIMIT 1
                """;
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, stockItemId);
                ps.setString(2, voucherType.name());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        BigDecimal rate = MoneyUtils.of(rs.getString("rate"));
                        if (MoneyUtils.isPositive(rate)) {
                            return Optional.of(rate);
                        }
                    }
                    return Optional.empty();
                }
            }
        });
    }

    @Override
    public List<CostCentre> findAllCostCentres() {
        String sql = "SELECT id, name, category, is_active FROM cost_centres WHERE is_active = 1 ORDER BY name";
        return transactionManager.executeReadOnly(conn -> {
            List<CostCentre> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new CostCentre(
                            rs.getLong("id"),
                            rs.getString("name"),
                            rs.getString("category"),
                            rs.getInt("is_active") == 1
                    ));
                }
            }
            return list;
        });
    }

    @Override
    public CostCentre getOrCreateCostCentre(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Cost Centre name must not be blank");
        }
        String trimmed = name.trim();
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement sel = conn.prepareStatement(
                    "SELECT id, name, category, is_active FROM cost_centres WHERE name = ? COLLATE NOCASE")) {
                sel.setString(1, trimmed);
                try (ResultSet rs = sel.executeQuery()) {
                    if (rs.next()) {
                        return new CostCentre(rs.getLong("id"), rs.getString("name"),
                                rs.getString("category"), rs.getInt("is_active") == 1);
                    }
                }
            }
            try (PreparedStatement ins = conn.prepareStatement(
                    "INSERT INTO cost_centres (name) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
                ins.setString(1, trimmed);
                ins.executeUpdate();
                try (ResultSet keys = ins.getGeneratedKeys()) {
                    keys.next();
                    return new CostCentre(keys.getLong(1), trimmed, "Primary Cost Category", true);
                }
            }
        });
    }

    private Optional<Voucher> findByIdInternal(Connection conn, long id) throws SQLException {
        String sql = HEADER_SELECT + " WHERE v.id = ?";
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
        String origDateRaw = rs.getString("original_invoice_date");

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
                loadInventoryEntries(conn, voucherId),
                VoucherTemplateMode.fromString(rs.getString("entry_mode"), null),
                rs.getString("original_invoice_no"),
                origDateRaw == null || origDateRaw.isBlank() ? null : LocalDate.parse(origDateRaw),
                rs.getString("note_reason"),
                rs.getString("statutory_adjustment_reason"),
                rs.getString("dispatch_details"),
                loadItemLines(conn, voucherId),
                loadBillAllocations(conn, voucherId),
                loadBankAllocations(conn, voucherId),
                loadCostCentreAllocations(conn, voucherId),
                loadTdsEntries(conn, voucherId)
        );
    }

    private List<CostCentreAllocation> loadCostCentreAllocations(Connection conn, long voucherId) throws SQLException {
        List<CostCentreAllocation> list = new ArrayList<>();
        String sql = """
                SELECT a.id, a.voucher_id, a.voucher_entry_id, a.ledger_id, a.cost_centre_id,
                       cc.name AS cost_centre_name, a.entry_type, a.amount
                FROM voucher_cost_centre_allocations a
                JOIN cost_centres cc ON cc.id = a.cost_centre_id
                WHERE a.voucher_id = ?
                ORDER BY a.id
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new CostCentreAllocation(
                            rs.getLong("id"),
                            rs.getLong("voucher_id"),
                            getNullableLong(rs, "voucher_entry_id"),
                            rs.getLong("ledger_id"),
                            rs.getLong("cost_centre_id"),
                            rs.getString("cost_centre_name"),
                            DrCr.valueOf(rs.getString("entry_type")),
                            MoneyUtils.of(rs.getString("amount"))
                    ));
                }
            }
        }
        return list;
    }

    private List<VoucherTdsEntry> loadTdsEntries(Connection conn, long voucherId) throws SQLException {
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
                            MoneyUtils.of(rs.getString("gross_amount")),
                            MoneyUtils.of(rs.getString("applied_rate")),
                            MoneyUtils.of(rs.getString("tds_amount")),
                            rs.getInt("pan_missing_206aa") == 1,
                            rs.getInt("challan_paid") == 1
                    ));
                }
            }
        }
        return list;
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

    private List<VoucherItemLine> loadItemLines(Connection conn, long voucherId) throws SQLException {
        String sql = """
                SELECT vil.id, vil.line_no, vil.line_kind, vil.stock_item_id,
                       COALESCE(vil.item_name, si.name) AS resolved_item_name,
                       vil.ledger_id, l.name AS ledger_name,
                       vil.godown_id, g.name AS godown_name,
                       vil.hsn_sac_code, vil.quantity, vil.unit_symbol,
                       vil.rate, vil.discount_percent, vil.taxable_amount,
                       vil.gst_rate, vil.cgst_amount, vil.sgst_amount,
                       vil.igst_amount, vil.cess_amount, vil.total_amount,
                       vil.billed_unit_id, vil.billed_qty, vil.base_qty
                FROM voucher_item_lines vil
                LEFT JOIN stock_items si ON si.id = vil.stock_item_id
                LEFT JOIN ledgers l ON l.id = vil.ledger_id
                LEFT JOIN godowns g ON g.id = vil.godown_id
                WHERE vil.voucher_id = ?
                ORDER BY vil.line_no
                """;
        List<VoucherItemLine> lines = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(new VoucherItemLine(
                            rs.getLong("id"),
                            rs.getInt("line_no"),
                            VoucherItemLine.LineKind.valueOf(rs.getString("line_kind")),
                            getNullableLong(rs, "stock_item_id"),
                            rs.getString("resolved_item_name"),
                            getNullableLong(rs, "ledger_id"),
                            rs.getString("ledger_name"),
                            getNullableLong(rs, "godown_id"),
                            rs.getString("godown_name"),
                            rs.getString("hsn_sac_code"),
                            MoneyUtils.of(rs.getString("quantity")),
                            rs.getString("unit_symbol"),
                            MoneyUtils.of(rs.getString("rate")),
                            MoneyUtils.of(rs.getString("discount_percent")),
                            MoneyUtils.of(rs.getString("taxable_amount")),
                            MoneyUtils.of(rs.getString("gst_rate")),
                            MoneyUtils.of(rs.getString("cgst_amount")),
                            MoneyUtils.of(rs.getString("sgst_amount")),
                            MoneyUtils.of(rs.getString("igst_amount")),
                            MoneyUtils.of(rs.getString("cess_amount")),
                            MoneyUtils.of(rs.getString("total_amount")),
                            getNullableLong(rs, "billed_unit_id"),
                            MoneyUtils.of(rs.getString("billed_qty")),
                            MoneyUtils.of(rs.getString("base_qty"))
                    ));
                }
            }
        }
        return lines;
    }

    private List<BillAllocation> loadBillAllocations(Connection conn, long voucherId) throws SQLException {
        String sql = """
                SELECT ba.id, ba.voucher_id, ba.voucher_entry_id, ba.ledger_id, l.name AS ledger_name,
                       ba.ref_type, ba.bill_name, ba.bill_date, ba.due_date,
                       ba.dr_cr, ba.amount, ba.settled_against_bill_id
                FROM bill_allocations ba
                JOIN ledgers l ON l.id = ba.ledger_id
                WHERE ba.voucher_id = ?
                ORDER BY ba.id
                """;
        List<BillAllocation> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String bDate = rs.getString("bill_date");
                    String dDate = rs.getString("due_date");
                    list.add(new BillAllocation(
                            rs.getLong("id"),
                            rs.getLong("voucher_id"),
                            getNullableLong(rs, "voucher_entry_id"),
                            rs.getLong("ledger_id"),
                            rs.getString("ledger_name"),
                            BillRefType.valueOf(rs.getString("ref_type")),
                            rs.getString("bill_name"),
                            bDate == null || bDate.isBlank() ? null : LocalDate.parse(bDate),
                            dDate == null || dDate.isBlank() ? null : LocalDate.parse(dDate),
                            DrCr.valueOf(rs.getString("dr_cr")),
                            MoneyUtils.of(rs.getString("amount")),
                            getNullableLong(rs, "settled_against_bill_id")
                    ));
                }
            }
        }
        return list;
    }

    private List<BankAllocation> loadBankAllocations(Connection conn, long voucherId) throws SQLException {
        String sql = """
                SELECT bk.id, bk.voucher_id, bk.voucher_entry_id, bk.bank_ledger_id, l.name AS bank_ledger_name,
                       bk.transaction_type, bk.instrument_no, bk.instrument_date,
                       bk.favouring_name, bk.bank_name, bk.branch_name, bk.utr_no,
                       bk.amount, bk.denomination_json
                FROM bank_allocations bk
                JOIN ledgers l ON l.id = bk.bank_ledger_id
                WHERE bk.voucher_id = ?
                ORDER BY bk.id
                """;
        List<BankAllocation> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, voucherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String instDate = rs.getString("instrument_date");
                    list.add(new BankAllocation(
                            rs.getLong("id"),
                            rs.getLong("voucher_id"),
                            getNullableLong(rs, "voucher_entry_id"),
                            rs.getLong("bank_ledger_id"),
                            rs.getString("bank_ledger_name"),
                            BankTransactionType.valueOf(rs.getString("transaction_type")),
                            rs.getString("instrument_no"),
                            instDate == null || instDate.isBlank() ? null : LocalDate.parse(instDate),
                            rs.getString("favouring_name"),
                            rs.getString("bank_name"),
                            rs.getString("branch_name"),
                            rs.getString("utr_no"),
                            MoneyUtils.of(rs.getString("amount")),
                            rs.getString("denomination_json")
                    ));
                }
            }
        }
        return list;
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }
}

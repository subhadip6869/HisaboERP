package app.vercel.originsd.hisaboerp.features.accounts.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentreRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class SqliteCostCentreRepository implements CostCentreRepository {

    private final TransactionManager transactionManager;

    public SqliteCostCentreRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public List<CostCentre> findAllActive() {
        return transactionManager.executeReadOnly(conn -> {
            List<CostCentre> list = new ArrayList<>();
            String sql = "SELECT id, name, parent_id, category, is_active FROM cost_centres WHERE is_active = 1 ORDER BY name COLLATE NOCASE";
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
            return list;
        });
    }

    @Override
    public Optional<CostCentre> findById(long id) {
        return transactionManager.executeReadOnly(conn -> {
            String sql = "SELECT id, name, parent_id, category, is_active FROM cost_centres WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public CostCentre insert(Connection conn, CostCentre cc) {
        String sql = "INSERT INTO cost_centres (name, parent_id, category, is_active) VALUES (?, ?, ?, 1)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, cc.name());
            if (cc.parentId() != null) {
                ps.setLong(2, cc.parentId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, cc.category());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new CostCentre(keys.getLong(1), cc.name(), cc.parentId(), cc.category(), true);
                }
                throw new IllegalStateException("Failed to retrieve Cost Centre ID");
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to insert Cost Centre: " + ex.getMessage(), ex);
        }
    }

    @Override
    public CostCentre update(Connection conn, CostCentre cc) {
        String sql = "UPDATE cost_centres SET name = ?, parent_id = ?, category = ? WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, cc.name());
            if (cc.parentId() != null) {
                ps.setLong(2, cc.parentId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, cc.category());
            ps.setLong(4, cc.id());
            ps.executeUpdate();
            return cc;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to update Cost Centre: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void softDelete(Connection conn, long id) {
        String sql = "UPDATE cost_centres SET is_active = 0, name = name || ' [deleted#' || id || ']' WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to delete Cost Centre: " + ex.getMessage(), ex);
        }
    }

    @Override
    public int countUsages(long costCentreId) {
        return transactionManager.executeReadOnly(conn -> {
            int total = 0;
            String sql1 = """
                    SELECT COUNT(*) FROM voucher_cost_centre_allocations a
                    JOIN vouchers v ON v.id = a.voucher_id
                    WHERE a.cost_centre_id = ? AND v.status = 'POSTED'
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql1)) {
                ps.setLong(1, costCentreId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) total += rs.getInt(1);
                }
            }
            String sql2 = """
                    SELECT COUNT(*) FROM voucher_entries ve
                    JOIN vouchers v ON v.id = ve.voucher_id
                    WHERE ve.cost_centre_id = ? AND v.status = 'POSTED'
                    """;
            try (PreparedStatement ps = conn.prepareStatement(sql2)) {
                ps.setLong(1, costCentreId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) total += rs.getInt(1);
                }
            }
            return total;
        });
    }

    @Override
    public void replaceVoucherAllocations(Connection conn, long voucherId, List<CostCentreAllocation> allocations) {
        try (PreparedStatement del = conn.prepareStatement(
                "DELETE FROM voucher_cost_centre_allocations WHERE voucher_id = ?")) {
            del.setLong(1, voucherId);
            del.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to clear cost centre allocations: " + ex.getMessage(), ex);
        }

        if (allocations == null || allocations.isEmpty()) {
            return;
        }
        String ins = """
                INSERT INTO voucher_cost_centre_allocations
                    (voucher_id, voucher_entry_id, ledger_id, cost_centre_id, entry_type, amount)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(ins)) {
            for (CostCentreAllocation a : allocations) {
                ps.setLong(1, voucherId);
                if (a.voucherEntryId() != null) {
                    ps.setLong(2, a.voucherEntryId());
                } else {
                    ps.setNull(2, Types.INTEGER);
                }
                ps.setLong(3, a.ledgerId());
                ps.setLong(4, a.costCentreId());
                ps.setString(5, a.entryType().name());
                ps.setString(6, MoneyUtils.scaleInternal(a.amount()).toPlainString());
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to save cost centre allocations: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<CostCentreAllocation> findAllocationsByVoucher(long voucherId) {
        return transactionManager.executeReadOnly(conn -> {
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
                        long entryId = rs.getLong("voucher_entry_id");
                        Long entryIdObj = rs.wasNull() ? null : entryId;
                        list.add(new CostCentreAllocation(
                                rs.getLong("id"),
                                rs.getLong("voucher_id"),
                                entryIdObj,
                                rs.getLong("ledger_id"),
                                rs.getLong("cost_centre_id"),
                                rs.getString("cost_centre_name"),
                                DrCr.valueOf(rs.getString("entry_type")),
                                new BigDecimal(rs.getString("amount"))
                        ));
                    }
                }
            }
            return list;
        });
    }

    private static CostCentre mapRow(ResultSet rs) throws SQLException {
        long pid = rs.getLong("parent_id");
        Long parentId = rs.wasNull() ? null : pid;
        return new CostCentre(
                rs.getLong("id"),
                rs.getString("name"),
                parentId,
                rs.getString("category"),
                rs.getInt("is_active") == 1
        );
    }
}

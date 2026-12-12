package app.vercel.originsd.hisaboerp.features.inventory.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;

import java.math.BigDecimal;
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
 * SQLite JDBC implementation of StockItemRepository.
 */
public final class SqliteStockItemRepository implements StockItemRepository {

    private static final String ITEM_SELECT = """
            SELECT i.id, i.name, i.alias, i.stock_group_id, g.name AS group_name,
                   i.unit_id, u.symbol AS unit_symbol, i.hsn_sac_code, i.gst_taxability,
                   i.gst_rate, i.cgst_rate, i.sgst_rate, i.igst_rate,
                   i.opening_qty, i.opening_rate, i.opening_value,
                   i.current_qty, i.current_value, i.is_active
            FROM stock_items i
            JOIN units_of_measure u ON u.id = i.unit_id
            LEFT JOIN stock_groups g ON g.id = i.stock_group_id
            """;

    private final TransactionManager transactionManager;

    public SqliteStockItemRepository(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public List<UnitOfMeasure> findAllUnits() {
        String sql = "SELECT id, symbol, formal_name, uqc_code, decimal_places FROM units_of_measure ORDER BY symbol";
        return transactionManager.executeReadOnly(conn -> {
            List<UnitOfMeasure> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new UnitOfMeasure(
                            rs.getLong("id"),
                            rs.getString("symbol"),
                            rs.getString("formal_name"),
                            rs.getString("uqc_code"),
                            rs.getInt("decimal_places")
                    ));
                }
            }
            return list;
        });
    }

    @Override
    public UnitOfMeasure createUnit(String symbol, String formalName, String uqcCode, int decimalPlaces) {
        String sql = "INSERT INTO units_of_measure (symbol, formal_name, uqc_code, decimal_places) VALUES (?, ?, ?, ?)";
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, symbol.trim());
                ps.setString(2, formalName == null || formalName.isBlank() ? symbol.trim() : formalName.trim());
                ps.setString(3, uqcCode);
                ps.setInt(4, decimalPlaces);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new UnitOfMeasure(keys.getLong(1), symbol.trim(), formalName, uqcCode, decimalPlaces);
                }
            }
        });
    }

    @Override
    public List<StockGroup> findAllStockGroups() {
        String sql = "SELECT id, name, parent_id, should_quantities_be_added FROM stock_groups ORDER BY name";
        return transactionManager.executeReadOnly(conn -> {
            List<StockGroup> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long parentRaw = rs.getLong("parent_id");
                    Long parentId = rs.wasNull() ? null : parentRaw;
                    list.add(new StockGroup(
                            rs.getLong("id"),
                            rs.getString("name"),
                            parentId,
                            rs.getInt("should_quantities_be_added") == 1
                    ));
                }
            }
            return list;
        });
    }

    @Override
    public StockGroup createStockGroup(String name, Long parentId) {
        String sql = "INSERT INTO stock_groups (name, parent_id, should_quantities_be_added) VALUES (?, ?, 1)";
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name.trim());
                if (parentId != null) {
                    ps.setLong(2, parentId);
                } else {
                    ps.setNull(2, java.sql.Types.INTEGER);
                }
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new StockGroup(keys.getLong(1), name.trim(), parentId, true);
                }
            }
        });
    }

    @Override
    public List<Godown> findAllGodowns() {
        String sql = "SELECT id, name, parent_id, address, is_primary FROM godowns ORDER BY is_primary DESC, name";
        return transactionManager.executeReadOnly(conn -> {
            List<Godown> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long parentRaw = rs.getLong("parent_id");
                    Long parentId = rs.wasNull() ? null : parentRaw;
                    list.add(new Godown(
                            rs.getLong("id"),
                            rs.getString("name"),
                            parentId,
                            rs.getString("address"),
                            rs.getInt("is_primary") == 1
                    ));
                }
            }
            return list;
        });
    }

    @Override
    public Godown createGodown(String name, String address) {
        String sql = "INSERT INTO godowns (name, address, is_primary) VALUES (?, ?, 0)";
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name.trim());
                ps.setString(2, address);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new Godown(keys.getLong(1), name.trim(), null, address, false);
                }
            }
        });
    }

    @Override
    public List<StockItem> findAllActiveItems() {
        String sql = ITEM_SELECT + " WHERE i.is_active = 1 ORDER BY i.name";
        return transactionManager.executeReadOnly(conn -> {
            List<StockItem> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapItem(rs));
                }
            }
            return list;
        });
    }

    @Override
    public Optional<StockItem> findItemByName(String name) {
        String sql = ITEM_SELECT + " WHERE i.name = ? COLLATE NOCASE";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapItem(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public Optional<StockItem> findItemById(long id) {
        String sql = ITEM_SELECT + " WHERE i.id = ?";
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapItem(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public StockItem createItem(StockItem item) {
        String sql = """
                INSERT INTO stock_items (
                    name, alias, stock_group_id, unit_id, hsn_sac_code, gst_taxability,
                    gst_rate, cgst_rate, sgst_rate, igst_rate,
                    opening_qty, opening_rate, opening_value, current_qty, current_value, is_active
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
                """;
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, item.name().trim());
                ps.setString(2, item.alias());
                if (item.stockGroupId() != null) {
                    ps.setLong(3, item.stockGroupId());
                } else {
                    ps.setNull(3, java.sql.Types.INTEGER);
                }
                ps.setLong(4, item.unitId());
                ps.setString(5, item.hsnSacCode());
                ps.setString(6, item.gstTaxability().name());
                ps.setString(7, MoneyUtils.toDbString(item.gstRate()));
                ps.setString(8, MoneyUtils.toDbString(item.cgstRate()));
                ps.setString(9, MoneyUtils.toDbString(item.sgstRate()));
                ps.setString(10, MoneyUtils.toDbString(item.igstRate()));
                ps.setString(11, MoneyUtils.toDbString(item.openingQty()));
                ps.setString(12, MoneyUtils.toDbString(item.openingRate()));
                ps.setString(13, MoneyUtils.toDbString(item.openingValue()));
                ps.setString(14, MoneyUtils.toDbString(item.currentQty()));
                ps.setString(15, MoneyUtils.toDbString(item.currentValue()));
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return findItemById(keys.getLong(1)).orElseThrow();
                }
            }
        });
    }

    @Override
    public void updateItem(StockItem item) {
        String sql = """
                UPDATE stock_items SET name = ?, unit_id = ?, hsn_sac_code = ?, gst_taxability = ?,
                       gst_rate = ?, cgst_rate = ?, sgst_rate = ?, igst_rate = ?, updated_at = datetime('now')
                WHERE id = ?
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, item.name().trim());
                ps.setLong(2, item.unitId());
                ps.setString(3, item.hsnSacCode());
                ps.setString(4, item.gstTaxability().name());
                ps.setString(5, MoneyUtils.toDbString(item.gstRate()));
                ps.setString(6, MoneyUtils.toDbString(item.cgstRate()));
                ps.setString(7, MoneyUtils.toDbString(item.sgstRate()));
                ps.setString(8, MoneyUtils.toDbString(item.igstRate()));
                ps.setLong(9, item.id());
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void softDeleteItem(long stockItemId) {
        String sql = "UPDATE stock_items SET is_active = 0, updated_at = datetime('now') WHERE id = ?";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, stockItemId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void updateStockBalance(Connection conn, long stockItemId, BigDecimal newQty, BigDecimal newValue) throws SQLException {
        String sql = "UPDATE stock_items SET current_qty = ?, current_value = ?, updated_at = datetime('now') WHERE id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, MoneyUtils.toDbString(newQty));
            ps.setString(2, MoneyUtils.toDbString(newValue));
            ps.setLong(3, stockItemId);
            ps.executeUpdate();
        }
    }

    @Override
    public BigDecimal getAvailableStock(long stockItemId, Long godownId, LocalDate upToDate, Long excludeVoucherId) {
        return transactionManager.executeReadOnly(conn ->
                computeStockQty(conn, stockItemId, godownId, upToDate, excludeVoucherId));
    }

    @Override
    public void recomputeStockBalance(Connection conn, long stockItemId) throws SQLException {
        String obSql = "SELECT opening_qty, opening_value FROM stock_items WHERE id = ?";
        BigDecimal qty = MoneyUtils.ZERO;
        BigDecimal value = MoneyUtils.ZERO;
        try (PreparedStatement ps = conn.prepareStatement(obSql)) {
            ps.setLong(1, stockItemId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return;
                }
                qty = MoneyUtils.of(rs.getString("opening_qty"));
                value = MoneyUtils.of(rs.getString("opening_value"));
            }
        }
        String sql = """
                SELECT vie.movement_type, vie.quantity, vie.amount
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE vie.stock_item_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stockItemId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean isIn = "IN".equalsIgnoreCase(rs.getString("movement_type"));
                    BigDecimal moveQty = MoneyUtils.of(rs.getString("quantity"));
                    BigDecimal moveAmt = MoneyUtils.of(rs.getString("amount"));
                    qty = isIn ? MoneyUtils.add(qty, moveQty) : MoneyUtils.subtract(qty, moveQty);
                    value = isIn ? MoneyUtils.add(value, moveAmt) : MoneyUtils.subtract(value, moveAmt);
                }
            }
        }
        updateStockBalance(conn, stockItemId, qty, value);
    }

    private BigDecimal computeStockQty(
            Connection conn,
            long stockItemId,
            Long godownId,
            LocalDate upToDate,
            Long excludeVoucherId
    ) throws SQLException {
        BigDecimal qty = MoneyUtils.ZERO;
        if (godownId == null) {
            String obSql = "SELECT opening_qty FROM stock_items WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(obSql)) {
                ps.setLong(1, stockItemId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return MoneyUtils.ZERO;
                    }
                    qty = MoneyUtils.of(rs.getString("opening_qty"));
                }
            }
        }

        StringBuilder sql = new StringBuilder("""
                SELECT vie.movement_type, vie.quantity
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE vie.stock_item_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                """);
        if (godownId != null) {
            sql.append(" AND vie.godown_id = ?");
        }
        if (upToDate != null) {
            sql.append(" AND v.voucher_date <= ?");
        }
        if (excludeVoucherId != null) {
            sql.append(" AND v.id != ?");
        }
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setLong(idx++, stockItemId);
            if (godownId != null) {
                ps.setLong(idx++, godownId);
            }
            if (upToDate != null) {
                ps.setString(idx++, upToDate.toString());
            }
            if (excludeVoucherId != null) {
                ps.setLong(idx, excludeVoucherId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean isIn = "IN".equalsIgnoreCase(rs.getString("movement_type"));
                    BigDecimal moveQty = MoneyUtils.of(rs.getString("quantity"));
                    qty = isIn ? MoneyUtils.add(qty, moveQty) : MoneyUtils.subtract(qty, moveQty);
                }
            }
        }
        return qty;
    }

    private StockItem mapItem(ResultSet rs) throws SQLException {
        long groupRaw = rs.getLong("stock_group_id");
        Long groupId = rs.wasNull() ? null : groupRaw;
        return new StockItem(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("alias"),
                groupId,
                rs.getString("group_name"),
                rs.getLong("unit_id"),
                rs.getString("unit_symbol"),
                rs.getString("hsn_sac_code"),
                GstTaxability.valueOf(rs.getString("gst_taxability")),
                MoneyUtils.of(rs.getString("gst_rate")),
                MoneyUtils.of(rs.getString("cgst_rate")),
                MoneyUtils.of(rs.getString("sgst_rate")),
                MoneyUtils.of(rs.getString("igst_rate")),
                MoneyUtils.of(rs.getString("opening_qty")),
                MoneyUtils.of(rs.getString("opening_rate")),
                MoneyUtils.of(rs.getString("opening_value")),
                MoneyUtils.of(rs.getString("current_qty")),
                MoneyUtils.of(rs.getString("current_value")),
                rs.getInt("is_active") == 1
        );
    }
}

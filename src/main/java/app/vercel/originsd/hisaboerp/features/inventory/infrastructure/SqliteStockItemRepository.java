package app.vercel.originsd.hisaboerp.features.inventory.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.InventoryValuationService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.InventoryValuationService.StockMovement;
import app.vercel.originsd.hisaboerp.features.inventory.domain.InventoryValuationService.ValuationResult;
import app.vercel.originsd.hisaboerp.features.inventory.domain.ItemType;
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
 * SQLite JDBC implementation of StockItemRepository with Weighted Average Cost valuation
 * and derived-truth stock recomputation.
 */
public final class SqliteStockItemRepository implements StockItemRepository {

    private static final String ITEM_SELECT = """
            SELECT i.id, i.name, i.alias, i.stock_group_id, g.name AS group_name,
                   i.unit_id, u.symbol AS unit_symbol, i.hsn_sac_code, i.gst_taxability,
                   i.gst_rate, i.cgst_rate, i.sgst_rate, i.igst_rate,
                   i.opening_qty, i.opening_rate, i.opening_value,
                   i.current_qty, i.current_value, i.is_active,
                   i.item_type, i.sku_barcode, i.alternate_unit_id, au.symbol AS alt_unit_symbol,
                   i.alt_unit_qty, i.base_unit_qty, i.cess_rate,
                   i.std_purchase_rate, i.std_selling_rate, i.reorder_level, i.default_godown_id
            FROM stock_items i
            JOIN units_of_measure u ON u.id = i.unit_id
            LEFT JOIN units_of_measure au ON au.id = i.alternate_unit_id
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
                ps.setString(2, formalName.trim());
                ps.setString(3, uqcCode == null ? "OTH" : uqcCode.trim().toUpperCase());
                ps.setInt(4, decimalPlaces);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new UnitOfMeasure(keys.getLong(1), symbol.trim(), formalName.trim(), uqcCode, decimalPlaces);
                }
            }
        });
    }

    @Override
    public void deleteUnit(long unitId) {
        String sql = "DELETE FROM units_of_measure WHERE id = ?";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, unitId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public int countItemsUsingUnit(long unitId) {
        String sql = "SELECT COUNT(*) FROM stock_items WHERE is_active = 1 AND (unit_id = ? OR alternate_unit_id = ?)";
        return queryIntCount(sql, unitId, unitId);
    }

    @Override
    public int countVoucherLinesUsingUnit(long unitId) {
        String sql = """
                SELECT COUNT(DISTINCT v.id)
                FROM voucher_item_lines vil
                JOIN vouchers v ON v.id = vil.voucher_id
                WHERE v.status = 'POSTED' AND vil.billed_unit_id = ?
                """;
        return queryIntCount(sql, unitId);
    }

    @Override
    public List<StockGroup> findAllStockGroups() {
        String sql = """
                SELECT id, name, parent_id, should_quantities_be_added,
                       default_hsn_sac, default_gst_rate, is_system_default
                FROM stock_groups
                ORDER BY is_system_default DESC, name
                """;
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
                            rs.getInt("should_quantities_be_added") == 1,
                            rs.getString("default_hsn_sac"),
                            MoneyUtils.of(rs.getString("default_gst_rate")),
                            rs.getInt("is_system_default") == 1
                    ));
                }
            }
            return list;
        });
    }

    @Override
    public StockGroup createStockGroup(String name, Long parentId) {
        return createStockGroup(name, parentId, null, MoneyUtils.ZERO);
    }

    @Override
    public StockGroup createStockGroup(String name, Long parentId, String defaultHsnSac, BigDecimal defaultGstRate) {
        String sql = """
                INSERT INTO stock_groups (name, parent_id, should_quantities_be_added, default_hsn_sac, default_gst_rate, is_system_default)
                VALUES (?, ?, 1, ?, ?, 0)
                """;
        BigDecimal scaledGst = MoneyUtils.scaleInternal(defaultGstRate);
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name.trim());
                if (parentId != null) {
                    ps.setLong(2, parentId);
                } else {
                    ps.setNull(2, java.sql.Types.INTEGER);
                }
                ps.setString(3, defaultHsnSac);
                ps.setString(4, MoneyUtils.toDbString(scaledGst));
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new StockGroup(keys.getLong(1), name.trim(), parentId, true, defaultHsnSac, scaledGst, false);
                }
            }
        });
    }

    @Override
    public void updateStockGroup(long groupId, String name, Long parentId, String defaultHsnSac, BigDecimal defaultGstRate) {
        String sql = """
                UPDATE stock_groups
                SET name = ?, parent_id = ?, default_hsn_sac = ?, default_gst_rate = ?
                WHERE id = ? AND is_system_default = 0
                """;
        BigDecimal scaledGst = MoneyUtils.scaleInternal(defaultGstRate);
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name.trim());
                if (parentId != null) {
                    ps.setLong(2, parentId);
                } else {
                    ps.setNull(2, java.sql.Types.INTEGER);
                }
                ps.setString(3, defaultHsnSac);
                ps.setString(4, MoneyUtils.toDbString(scaledGst));
                ps.setLong(5, groupId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void deleteStockGroup(long groupId) {
        String sql = "DELETE FROM stock_groups WHERE id = ? AND is_system_default = 0";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, groupId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public int countChildStockGroups(long groupId) {
        return queryIntCount("SELECT COUNT(*) FROM stock_groups WHERE parent_id = ?", groupId);
    }

    @Override
    public int countItemsInStockGroup(long groupId) {
        return queryIntCount("SELECT COUNT(*) FROM stock_items WHERE stock_group_id = ? AND is_active = 1", groupId);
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
    public void updateGodown(long godownId, String name, String address) {
        String sql = "UPDATE godowns SET name = ?, address = ? WHERE id = ?";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, name.trim());
                ps.setString(2, address);
                ps.setLong(3, godownId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void deleteGodown(long godownId) {
        String sql = "DELETE FROM godowns WHERE id = ? AND is_primary = 0";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, godownId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public int countVoucherMovementsInGodown(long godownId) {
        String sql = """
                SELECT COUNT(DISTINCT v.id)
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE v.status = 'POSTED' AND vie.godown_id = ?
                """;
        return queryIntCount(sql, godownId);
    }

    @Override
    public int countItemsWithDefaultGodown(long godownId) {
        return queryIntCount("SELECT COUNT(*) FROM stock_items WHERE is_active = 1 AND default_godown_id = ?", godownId);
    }

    @Override
    public List<GodownStockRow> getGodownStockSummary(long godownId) {
        List<StockItem> goods = findAllActiveItems().stream()
                .filter(i -> !i.isService())
                .toList();
        List<GodownStockRow> result = new ArrayList<>();
        for (StockItem item : goods) {
            BigDecimal movedInGodown = getAvailableStock(item.id(), godownId, null, null);
            BigDecimal openingInGodown = (item.defaultGodownId() != null && item.defaultGodownId() == godownId)
                    || (item.defaultGodownId() == null && isPrimaryGodown(godownId))
                    ? item.openingQty()
                    : MoneyUtils.ZERO;
            BigDecimal total = MoneyUtils.add(openingInGodown, movedInGodown);
            if (!MoneyUtils.isZero(total)) {
                result.add(new GodownStockRow(item.id(), item.name(), item.unitSymbol(), total));
            }
        }
        return result;
    }

    private boolean isPrimaryGodown(long godownId) {
        return queryIntCount("SELECT COUNT(*) FROM godowns WHERE id = ? AND is_primary = 1", godownId) > 0;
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
        String sql = ITEM_SELECT + " WHERE i.name = ? COLLATE NOCASE AND i.is_active = 1";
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
                    gst_rate, cgst_rate, sgst_rate, igst_rate, cess_rate,
                    opening_qty, opening_rate, opening_value, current_qty, current_value, is_active,
                    item_type, sku_barcode, alternate_unit_id, alt_unit_qty, base_unit_qty,
                    std_purchase_rate, std_selling_rate, reorder_level, default_godown_id
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        return transactionManager.executeInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, item.name().trim());
                ps.setString(2, item.alias());
                setNullableLong(ps, 3, item.stockGroupId());
                ps.setLong(4, item.unitId());
                ps.setString(5, item.hsnSacCode());
                ps.setString(6, item.gstTaxability().name());
                ps.setString(7, MoneyUtils.toDbString(item.gstRate()));
                ps.setString(8, MoneyUtils.toDbString(item.cgstRate()));
                ps.setString(9, MoneyUtils.toDbString(item.sgstRate()));
                ps.setString(10, MoneyUtils.toDbString(item.igstRate()));
                ps.setString(11, MoneyUtils.toDbString(item.cessRate()));
                ps.setString(12, MoneyUtils.toDbString(item.openingQty()));
                ps.setString(13, MoneyUtils.toDbString(item.openingRate()));
                ps.setString(14, MoneyUtils.toDbString(item.openingValue()));
                ps.setString(15, MoneyUtils.toDbString(item.currentQty()));
                ps.setString(16, MoneyUtils.toDbString(item.currentValue()));
                ps.setString(17, item.itemType().name());
                ps.setString(18, item.skuBarcode());
                setNullableLong(ps, 19, item.alternateUnitId());
                ps.setString(20, MoneyUtils.toDbString(item.altUnitQty()));
                ps.setString(21, MoneyUtils.toDbString(item.baseUnitQty()));
                ps.setString(22, MoneyUtils.toDbString(item.stdPurchaseRate()));
                ps.setString(23, MoneyUtils.toDbString(item.stdSellingRate()));
                ps.setString(24, MoneyUtils.toDbString(item.reorderLevel()));
                setNullableLong(ps, 25, item.defaultGodownId());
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
                UPDATE stock_items
                SET name = ?, alias = ?, stock_group_id = ?, unit_id = ?, hsn_sac_code = ?, gst_taxability = ?,
                    gst_rate = ?, cgst_rate = ?, sgst_rate = ?, igst_rate = ?, cess_rate = ?,
                    opening_qty = ?, opening_rate = ?, opening_value = ?,
                    item_type = ?, sku_barcode = ?, alternate_unit_id = ?, alt_unit_qty = ?, base_unit_qty = ?,
                    std_purchase_rate = ?, std_selling_rate = ?, reorder_level = ?, default_godown_id = ?,
                    updated_at = datetime('now')
                WHERE id = ?
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, item.name().trim());
                ps.setString(2, item.alias());
                setNullableLong(ps, 3, item.stockGroupId());
                ps.setLong(4, item.unitId());
                ps.setString(5, item.hsnSacCode());
                ps.setString(6, item.gstTaxability().name());
                ps.setString(7, MoneyUtils.toDbString(item.gstRate()));
                ps.setString(8, MoneyUtils.toDbString(item.cgstRate()));
                ps.setString(9, MoneyUtils.toDbString(item.sgstRate()));
                ps.setString(10, MoneyUtils.toDbString(item.igstRate()));
                ps.setString(11, MoneyUtils.toDbString(item.cessRate()));
                ps.setString(12, MoneyUtils.toDbString(item.openingQty()));
                ps.setString(13, MoneyUtils.toDbString(item.openingRate()));
                ps.setString(14, MoneyUtils.toDbString(item.openingValue()));
                ps.setString(15, item.itemType().name());
                ps.setString(16, item.skuBarcode());
                setNullableLong(ps, 17, item.alternateUnitId());
                ps.setString(18, MoneyUtils.toDbString(item.altUnitQty()));
                ps.setString(19, MoneyUtils.toDbString(item.baseUnitQty()));
                ps.setString(20, MoneyUtils.toDbString(item.stdPurchaseRate()));
                ps.setString(21, MoneyUtils.toDbString(item.stdSellingRate()));
                ps.setString(22, MoneyUtils.toDbString(item.reorderLevel()));
                setNullableLong(ps, 23, item.defaultGodownId());
                ps.setLong(24, item.id());
                ps.executeUpdate();
            }
            recomputeStockBalance(conn, item.id());
        });
    }

    @Override
    public void softDeleteItem(long stockItemId) {
        String sql = """
                UPDATE stock_items
                SET is_active = 0,
                    name = name || ' [deleted#' || id || ']',
                    updated_at = datetime('now')
                WHERE id = ?
                """;
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, stockItemId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public int countPostedVoucherUsages(long stockItemId) {
        String sql = """
                SELECT COUNT(DISTINCT v.id)
                FROM vouchers v
                WHERE v.status = 'POSTED'
                  AND (
                    EXISTS (SELECT 1 FROM voucher_inventory_entries vie WHERE vie.voucher_id = v.id AND vie.stock_item_id = ?)
                    OR EXISTS (SELECT 1 FROM voucher_item_lines vil WHERE vil.voucher_id = v.id AND vil.stock_item_id = ?)
                  )
                """;
        return queryIntCount(sql, stockItemId, stockItemId);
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
        ValuationResult val = evaluateItemOnConnection(conn, stockItemId, null, null);
        if (val != null) {
            updateStockBalance(conn, stockItemId, val.closingQty(), val.closingValue());
        }
    }

    @Override
    public ValuationResult evaluateStockItem(long stockItemId, LocalDate fromDate, LocalDate toDate) {
        return transactionManager.executeReadOnly(conn -> {
            ValuationResult res = evaluateItemOnConnection(conn, stockItemId, fromDate, toDate);
            return res != null ? res : InventoryValuationService.evaluate(
                    MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, List.of());
        });
    }

    @Override
    public BigDecimal computeTotalOpeningStockValue() {
        String sql = "SELECT opening_value FROM stock_items WHERE is_active = 1 AND item_type = 'GOODS'";
        return transactionManager.executeReadOnly(conn -> {
            BigDecimal total = MoneyUtils.ZERO;
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    total = MoneyUtils.add(total, MoneyUtils.of(rs.getString("opening_value")));
                }
            }
            return total;
        });
    }

    @Override
    public BigDecimal computeTotalClosingStockValue(LocalDate asOfDate) {
        List<StockItem> goods = findAllActiveItems().stream()
                .filter(i -> !i.isService())
                .toList();
        return transactionManager.executeReadOnly(conn -> {
            BigDecimal total = MoneyUtils.ZERO;
            for (StockItem item : goods) {
                ValuationResult val = evaluateItemOnConnection(conn, item.id(), null, asOfDate);
                if (val != null && MoneyUtils.isPositive(val.closingValue())) {
                    total = MoneyUtils.add(total, val.closingValue());
                }
            }
            return total;
        });
    }

    private ValuationResult evaluateItemOnConnection(
            Connection conn,
            long stockItemId,
            LocalDate fromDate,
            LocalDate toDate
    ) throws SQLException {
        String obSql = "SELECT item_type, opening_qty, opening_rate, opening_value FROM stock_items WHERE id = ?";
        BigDecimal opQty;
        BigDecimal opRate;
        BigDecimal opVal;
        try (PreparedStatement ps = conn.prepareStatement(obSql)) {
            ps.setLong(1, stockItemId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                if (ItemType.fromString(rs.getString("item_type")) == ItemType.SERVICE) {
                    return InventoryValuationService.evaluate(MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, List.of());
                }
                opQty = MoneyUtils.of(rs.getString("opening_qty"));
                opRate = MoneyUtils.of(rs.getString("opening_rate"));
                opVal = MoneyUtils.of(rs.getString("opening_value"));
            }
        }

        // If fromDate is provided, roll opening stock forward to just before fromDate
        if (fromDate != null) {
            List<StockMovement> priorMoves = loadMovements(conn, stockItemId, null, fromDate.minusDays(1));
            ValuationResult prior = InventoryValuationService.evaluate(opQty, opRate, opVal, priorMoves);
            opQty = prior.closingQty();
            opRate = prior.weightedAvgCost();
            opVal = prior.closingValue();
        }

        List<StockMovement> periodMoves = loadMovements(conn, stockItemId, fromDate, toDate);
        return InventoryValuationService.evaluate(opQty, opRate, opVal, periodMoves);
    }

    private List<StockMovement> loadMovements(
            Connection conn,
            long stockItemId,
            LocalDate fromDate,
            LocalDate toDate
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT vie.movement_type, vie.quantity, vie.amount
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE vie.stock_item_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                """);
        if (fromDate != null) {
            sql.append(" AND v.voucher_date >= ?");
        }
        if (toDate != null) {
            sql.append(" AND v.voucher_date <= ?");
        }
        sql.append(" ORDER BY v.voucher_date, v.id, vie.line_no");

        List<StockMovement> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setLong(idx++, stockItemId);
            if (fromDate != null) {
                ps.setString(idx++, fromDate.toString());
            }
            if (toDate != null) {
                ps.setString(idx, toDate.toString());
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean isIn = "IN".equalsIgnoreCase(rs.getString("movement_type"));
                    list.add(new StockMovement(
                            isIn,
                            MoneyUtils.of(rs.getString("quantity")),
                            MoneyUtils.of(rs.getString("amount"))
                    ));
                }
            }
        }
        return list;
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
            String obSql = "SELECT item_type, opening_qty FROM stock_items WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(obSql)) {
                ps.setLong(1, stockItemId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || ItemType.fromString(rs.getString("item_type")) == ItemType.SERVICE) {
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

    private int queryIntCount(String sql, long... params) {
        return transactionManager.executeReadOnly(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    ps.setLong(i + 1, params[i]);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    private static void setNullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value != null && value > 0) {
            ps.setLong(index, value);
        } else {
            ps.setNull(index, java.sql.Types.INTEGER);
        }
    }

    private StockItem mapItem(ResultSet rs) throws SQLException {
        long groupRaw = rs.getLong("stock_group_id");
        Long groupId = rs.wasNull() ? null : groupRaw;
        long altUnitRaw = rs.getLong("alternate_unit_id");
        Long altUnitId = rs.wasNull() ? null : altUnitRaw;
        long godownRaw = rs.getLong("default_godown_id");
        Long defaultGodownId = rs.wasNull() ? null : godownRaw;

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
                rs.getInt("is_active") == 1,
                ItemType.fromString(rs.getString("item_type")),
                rs.getString("sku_barcode"),
                altUnitId,
                rs.getString("alt_unit_symbol"),
                MoneyUtils.of(rs.getString("alt_unit_qty")),
                MoneyUtils.of(rs.getString("base_unit_qty")),
                MoneyUtils.of(rs.getString("cess_rate")),
                MoneyUtils.of(rs.getString("std_purchase_rate")),
                MoneyUtils.of(rs.getString("std_selling_rate")),
                MoneyUtils.of(rs.getString("reorder_level")),
                defaultGodownId
        );
    }
}

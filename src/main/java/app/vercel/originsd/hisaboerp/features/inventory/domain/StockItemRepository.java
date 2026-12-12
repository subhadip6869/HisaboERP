package app.vercel.originsd.hisaboerp.features.inventory.domain;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for Inventory Masters (Stock Items, Stock Groups, Units, Godowns).
 */
public interface StockItemRepository {

    List<UnitOfMeasure> findAllUnits();

    UnitOfMeasure createUnit(String symbol, String formalName, String uqcCode, int decimalPlaces);

    List<StockGroup> findAllStockGroups();

    StockGroup createStockGroup(String name, Long parentId);

    List<Godown> findAllGodowns();

    Godown createGodown(String name, String address);

    List<StockItem> findAllActiveItems();

    Optional<StockItem> findItemByName(String name);

    Optional<StockItem> findItemById(long id);

    StockItem createItem(StockItem item);

    void updateItem(StockItem item);

    void softDeleteItem(long stockItemId);

    void updateStockBalance(Connection conn, long stockItemId, BigDecimal newQty, BigDecimal newValue) throws SQLException;

    /**
     * Queries exact available stock quantity from opening_qty + POSTED non-optional movements,
     * optionally filtered by godownId, upToDate, and excluding {@code excludeVoucherId} (for Alter mode).
     */
    BigDecimal getAvailableStock(long stockItemId, Long godownId, LocalDate upToDate, Long excludeVoucherId);

    /**
     * Recomputes and persists exact derived current_qty and current_value from opening + POSTED non-optional movements.
     */
    void recomputeStockBalance(Connection conn, long stockItemId) throws SQLException;
}

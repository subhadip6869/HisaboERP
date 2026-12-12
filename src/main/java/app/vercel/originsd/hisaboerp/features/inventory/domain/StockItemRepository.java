package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.features.inventory.domain.InventoryValuationService.ValuationResult;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for Inventory Masters (Stock Items, Stock Groups, Units, Godowns)
 * and derived-truth stock valuation queries.
 */
public interface StockItemRepository {

    record GodownStockRow(long stockItemId, String itemName, String unitSymbol, BigDecimal qty) {
    }

    List<UnitOfMeasure> findAllUnits();

    UnitOfMeasure createUnit(String symbol, String formalName, String uqcCode, int decimalPlaces);

    void deleteUnit(long unitId);

    int countItemsUsingUnit(long unitId);

    int countVoucherLinesUsingUnit(long unitId);

    List<StockGroup> findAllStockGroups();

    StockGroup createStockGroup(String name, Long parentId);

    StockGroup createStockGroup(String name, Long parentId, String defaultHsnSac, BigDecimal defaultGstRate);

    void updateStockGroup(long groupId, String name, Long parentId, String defaultHsnSac, BigDecimal defaultGstRate);

    void deleteStockGroup(long groupId);

    int countChildStockGroups(long groupId);

    int countItemsInStockGroup(long groupId);

    List<Godown> findAllGodowns();

    Godown createGodown(String name, String address);

    void updateGodown(long godownId, String name, String address);

    void deleteGodown(long godownId);

    int countVoucherMovementsInGodown(long godownId);

    int countItemsWithDefaultGodown(long godownId);

    List<GodownStockRow> getGodownStockSummary(long godownId);

    List<StockItem> findAllActiveItems();

    Optional<StockItem> findItemByName(String name);

    Optional<StockItem> findItemById(long id);

    StockItem createItem(StockItem item);

    void updateItem(StockItem item);

    void softDeleteItem(long stockItemId);

    int countPostedVoucherUsages(long stockItemId);

    void updateStockBalance(Connection conn, long stockItemId, BigDecimal newQty, BigDecimal newValue) throws SQLException;

    BigDecimal getAvailableStock(long stockItemId, Long godownId, LocalDate upToDate, Long excludeVoucherId);

    void recomputeStockBalance(Connection conn, long stockItemId) throws SQLException;

    ValuationResult evaluateStockItem(long stockItemId, LocalDate fromDate, LocalDate toDate);

    BigDecimal computeTotalOpeningStockValue();

    BigDecimal computeTotalClosingStockValue(LocalDate asOfDate);
}

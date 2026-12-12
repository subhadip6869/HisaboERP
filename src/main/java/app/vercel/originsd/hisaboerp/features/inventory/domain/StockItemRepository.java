package app.vercel.originsd.hisaboerp.features.inventory.domain;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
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
}

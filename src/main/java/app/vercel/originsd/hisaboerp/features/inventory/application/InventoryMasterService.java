package app.vercel.originsd.hisaboerp.features.inventory.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.ItemType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository.GodownStockRow;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Application service for Inventory Masters (Stock Items, Stock Groups, Units, Godowns),
 * Opening Stock updates with Weighted Average Cost recalculation, and Safe Delete Guards.
 */
public final class InventoryMasterService {

    public record StockItemSaveRequest(
            ItemType itemType,
            String name,
            String skuBarcode,
            Long stockGroupId,
            long unitId,
            Long alternateUnitId,
            BigDecimal altUnitQty,
            BigDecimal baseUnitQty,
            GstTaxability taxability,
            String hsnSacCode,
            BigDecimal gstRate,
            BigDecimal cessRate,
            BigDecimal stdPurchaseRate,
            BigDecimal stdSellingRate,
            BigDecimal reorderLevel,
            BigDecimal openingQty,
            BigDecimal openingRate,
            Long defaultGodownId
    ) {
    }

    private final StockItemRepository repository;
    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public InventoryMasterService(
            StockItemRepository repository,
            TransactionManager transactionManager,
            AuditLogService auditLogService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public List<UnitOfMeasure> listUnits() {
        return repository.findAllUnits();
    }

    public UnitOfMeasure getOrCreateUnit(String symbol, String formalName, String uqcCode, int decimalPlaces) {
        if (symbol == null || symbol.isBlank()) {
            throw new AccountingValidationException("Unit symbol must not be blank.");
        }
        String trimmed = symbol.trim();
        return repository.findAllUnits().stream()
                .filter(u -> u.symbol().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseGet(() -> repository.createUnit(
                        trimmed,
                        formalName == null || formalName.isBlank() ? trimmed : formalName.trim(),
                        uqcCode == null || uqcCode.isBlank() ? "OTH" : uqcCode.trim().toUpperCase(),
                        Math.max(0, decimalPlaces)
                ));
    }

    public void deleteUnit(long unitId) {
        int itemCount = repository.countItemsUsingUnit(unitId);
        if (itemCount > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Unit: assigned to " + itemCount + " stock item(s).");
        }
        int voucherCount = repository.countVoucherLinesUsingUnit(unitId);
        if (voucherCount > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Unit: referenced in " + voucherCount + " posted voucher(s).");
        }
        repository.deleteUnit(unitId);
    }

    public List<StockGroup> listStockGroups() {
        return repository.findAllStockGroups();
    }

    public StockGroup getOrCreateStockGroup(String name, Long parentId) {
        return getOrCreateStockGroup(name, parentId, null, MoneyUtils.ZERO);
    }

    public StockGroup getOrCreateStockGroup(String name, Long parentId, String defaultHsnSac, BigDecimal defaultGstRate) {
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Stock Group name must not be blank.");
        }
        String trimmed = name.trim();
        return repository.findAllStockGroups().stream()
                .filter(g -> g.name().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseGet(() -> repository.createStockGroup(trimmed, parentId, trimOrNull(defaultHsnSac), defaultGstRate));
    }

    public StockGroup updateStockGroup(
            long groupId,
            String name,
            Long parentId,
            String defaultHsnSac,
            BigDecimal defaultGstRate
    ) {
        StockGroup existing = repository.findAllStockGroups().stream()
                .filter(g -> g.id() == groupId)
                .findFirst()
                .orElseThrow(() -> new AccountingValidationException("Stock Group not found."));
        if (existing.systemDefault()) {
            throw new AccountingValidationException("System Stock Group '" + existing.name() + "' cannot be modified.");
        }
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Stock Group name must not be blank.");
        }
        String trimmed = name.trim();
        repository.findAllStockGroups().stream()
                .filter(g -> g.name().equalsIgnoreCase(trimmed) && g.id() != groupId)
                .findFirst()
                .ifPresent(dup -> {
                    throw new AccountingValidationException("Stock Group already exists: " + trimmed);
                });
        if (parentId != null && (parentId == groupId || wouldCreateGroupCycle(groupId, parentId))) {
            throw new AccountingValidationException("Invalid parent Stock Group: cyclic hierarchy.");
        }
        repository.updateStockGroup(groupId, trimmed, parentId, trimOrNull(defaultHsnSac), defaultGstRate);
        return repository.findAllStockGroups().stream()
                .filter(g -> g.id() == groupId)
                .findFirst()
                .orElseThrow();
    }

    public void deleteStockGroup(long groupId) {
        StockGroup existing = repository.findAllStockGroups().stream()
                .filter(g -> g.id() == groupId)
                .findFirst()
                .orElseThrow(() -> new AccountingValidationException("Stock Group not found."));
        if (existing.systemDefault()) {
            throw new AccountingValidationException("System Stock Group '" + existing.name() + "' cannot be deleted.");
        }
        int children = repository.countChildStockGroups(groupId);
        if (children > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Stock Group '" + existing.name() + "': contains " + children + " sub-group(s).");
        }
        int items = repository.countItemsInStockGroup(groupId);
        if (items > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Stock Group '" + existing.name() + "': contains " + items + " stock item(s).");
        }
        repository.deleteStockGroup(groupId);
    }

    private boolean wouldCreateGroupCycle(long targetGroupId, long candidateParentId) {
        Map<Long, StockGroup> byId = new HashMap<>();
        for (StockGroup g : repository.findAllStockGroups()) {
            byId.put(g.id(), g);
        }
        Set<Long> visited = new HashSet<>();
        Long cursor = candidateParentId;
        while (cursor != null && visited.add(cursor)) {
            if (cursor == targetGroupId) {
                return true;
            }
            StockGroup node = byId.get(cursor);
            cursor = node != null ? node.parentId() : null;
        }
        return false;
    }

    public List<Godown> listGodowns() {
        return repository.findAllGodowns();
    }

    public Godown getOrCreateGodown(String name, String address) {
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Godown name must not be blank.");
        }
        String trimmed = name.trim();
        return repository.findAllGodowns().stream()
                .filter(g -> g.name().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseGet(() -> repository.createGodown(trimmed, trimOrNull(address)));
    }

    public Godown updateGodown(long godownId, String name, String address) {
        Godown existing = repository.findAllGodowns().stream()
                .filter(g -> g.id() == godownId)
                .findFirst()
                .orElseThrow(() -> new AccountingValidationException("Godown not found."));
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Godown name must not be blank.");
        }
        String trimmed = name.trim();
        repository.findAllGodowns().stream()
                .filter(g -> g.name().equalsIgnoreCase(trimmed) && g.id() != godownId)
                .findFirst()
                .ifPresent(dup -> {
                    throw new AccountingValidationException("Godown already exists: " + trimmed);
                });
        if (existing.primary() && !existing.name().equalsIgnoreCase(trimmed)) {
            throw new AccountingValidationException("Primary Godown '" + existing.name() + "' cannot be renamed.");
        }
        repository.updateGodown(godownId, trimmed, trimOrNull(address));
        return repository.findAllGodowns().stream()
                .filter(g -> g.id() == godownId)
                .findFirst()
                .orElseThrow();
    }

    public void deleteGodown(long godownId) {
        Godown existing = repository.findAllGodowns().stream()
                .filter(g -> g.id() == godownId)
                .findFirst()
                .orElseThrow(() -> new AccountingValidationException("Godown not found."));
        if (existing.primary()) {
            throw new AccountingValidationException("Primary Godown '" + existing.name() + "' cannot be deleted.");
        }
        int movements = repository.countVoucherMovementsInGodown(godownId);
        if (movements > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Godown '" + existing.name() + "': used in " + movements + " posted voucher(s).");
        }
        int items = repository.countItemsWithDefaultGodown(godownId);
        if (items > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Godown '" + existing.name() + "': default godown for " + items + " item(s).");
        }
        repository.deleteGodown(godownId);
    }

    public List<GodownStockRow> getGodownStockSummary(long godownId) {
        return repository.getGodownStockSummary(godownId);
    }

    public List<StockItem> listActiveItems() {
        return repository.findAllActiveItems();
    }

    public List<StockItem> filterItems(String query, Long groupIdFilter, boolean lowStockOnly) {
        String q = query == null ? "" : query.trim().toLowerCase();
        return listActiveItems().stream()
                .filter(item -> q.isEmpty()
                        || item.name().toLowerCase().contains(q)
                        || (item.skuBarcode() != null && item.skuBarcode().toLowerCase().contains(q))
                        || (item.hsnSacCode() != null && item.hsnSacCode().toLowerCase().contains(q)))
                .filter(item -> groupIdFilter == null || Objects.equals(groupIdFilter, item.stockGroupId()))
                .filter(item -> !lowStockOnly || item.isLowStock())
                .toList();
    }

    public StockItem createStockItem(
            String name,
            Long stockGroupId,
            long unitId,
            String hsnSacCode,
            GstTaxability taxability,
            BigDecimal gstRate,
            BigDecimal openingQty,
            BigDecimal openingRate
    ) {
        return createStockItem(new StockItemSaveRequest(
                ItemType.GOODS, name, null, stockGroupId, unitId,
                null, BigDecimal.ONE, BigDecimal.ONE,
                taxability, hsnSacCode, gstRate, MoneyUtils.ZERO,
                MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO,
                openingQty, openingRate, null
        ));
    }

    public StockItem createStockItem(StockItemSaveRequest req) {
        Objects.requireNonNull(req, "request must not be null");
        if (req.name() == null || req.name().isBlank()) {
            throw new AccountingValidationException("Stock Item name must not be blank.");
        }
        String trimmed = req.name().trim();
        if (repository.findItemByName(trimmed).isPresent()) {
            throw new AccountingValidationException("Stock Item already exists: " + trimmed);
        }

        ItemType itemType = req.itemType() != null ? req.itemType() : ItemType.GOODS;
        GstTaxability taxability = req.taxability() != null ? req.taxability() : GstTaxability.TAXABLE;
        BigDecimal effectiveGst = taxability == GstTaxability.TAXABLE ? MoneyUtils.scaleInternal(req.gstRate()) : MoneyUtils.ZERO;
        BigDecimal effectiveCess = taxability == GstTaxability.TAXABLE ? MoneyUtils.scaleInternal(req.cessRate()) : MoneyUtils.ZERO;
        BigDecimal halfRate = MoneyUtils.divide(effectiveGst, new BigDecimal("2"));

        boolean isService = itemType == ItemType.SERVICE;
        BigDecimal qty = isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.openingQty());
        BigDecimal itemRate = isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.openingRate());
        if (MoneyUtils.isNegative(qty) || MoneyUtils.isNegative(itemRate)) {
            throw new AccountingValidationException("Opening Qty and Rate cannot be negative.");
        }
        BigDecimal value = MoneyUtils.multiply(qty, itemRate);

        Long altUnitId = (!isService && req.alternateUnitId() != null && req.alternateUnitId() != req.unitId())
                ? req.alternateUnitId() : null;
        BigDecimal altQty = altUnitId != null ? validatePositiveOrOne(req.altUnitQty(), "Alternate unit qty") : MoneyUtils.of("1");
        BigDecimal baseQty = altUnitId != null ? validatePositiveOrOne(req.baseUnitQty(), "Base unit qty") : MoneyUtils.of("1");

        return transactionManager.executeInTransaction(conn -> {
            StockItem item = new StockItem(
                    0L, trimmed, null, req.stockGroupId(), null, req.unitId(), null,
                    trimOrNull(req.hsnSacCode()), taxability,
                    effectiveGst, halfRate, halfRate, effectiveGst,
                    qty, itemRate, value, qty, value, true,
                    itemType, trimOrNull(req.skuBarcode()), altUnitId, null, altQty, baseQty,
                    effectiveCess, MoneyUtils.scaleInternal(req.stdPurchaseRate()),
                    MoneyUtils.scaleInternal(req.stdSellingRate()),
                    isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.reorderLevel()),
                    isService ? null : req.defaultGodownId()
            );
            StockItem created = repository.createItem(item);
            auditLogService.record(
                    conn,
                    "STOCK_ITEM",
                    created.id(),
                    AuditAction.CREATE,
                    null,
                    "{\"name\":\"" + created.name() + "\",\"type\":\"" + created.itemType().name()
                            + "\",\"openingQty\":\"" + MoneyUtils.toDbString(created.openingQty()) + "\"}",
                    "Created stock item " + created.name()
            );
            return created;
        });
    }

    public StockItem updateStockItem(
            long itemId,
            String name,
            long unitId,
            String hsnSacCode,
            GstTaxability taxability,
            BigDecimal gstRate
    ) {
        StockItem existing = repository.findItemById(itemId)
                .orElseThrow(() -> new AccountingValidationException("Stock Item not found."));
        return updateStockItem(itemId, new StockItemSaveRequest(
                existing.itemType(), name, existing.skuBarcode(), existing.stockGroupId(), unitId,
                existing.alternateUnitId(), existing.altUnitQty(), existing.baseUnitQty(),
                taxability != null ? taxability : existing.gstTaxability(),
                hsnSacCode, gstRate, existing.cessRate(),
                existing.stdPurchaseRate(), existing.stdSellingRate(), existing.reorderLevel(),
                existing.openingQty(), existing.openingRate(), existing.defaultGodownId()
        ));
    }

    public StockItem updateStockItem(long itemId, StockItemSaveRequest req) {
        Objects.requireNonNull(req, "request must not be null");
        StockItem existing = repository.findItemById(itemId)
                .orElseThrow(() -> new AccountingValidationException("Stock Item not found."));
        if (req.name() == null || req.name().isBlank()) {
            throw new AccountingValidationException("Stock Item name must not be blank.");
        }
        String trimmed = req.name().trim();
        repository.findItemByName(trimmed).ifPresent(dup -> {
            if (dup.id() != itemId) {
                throw new AccountingValidationException("Another Stock Item named '" + trimmed + "' already exists.");
            }
        });

        ItemType itemType = req.itemType() != null ? req.itemType() : existing.itemType();
        GstTaxability taxability = req.taxability() != null ? req.taxability() : existing.gstTaxability();
        BigDecimal effectiveGst = taxability == GstTaxability.TAXABLE ? MoneyUtils.scaleInternal(req.gstRate()) : MoneyUtils.ZERO;
        BigDecimal effectiveCess = taxability == GstTaxability.TAXABLE ? MoneyUtils.scaleInternal(req.cessRate()) : MoneyUtils.ZERO;
        BigDecimal halfRate = MoneyUtils.divide(effectiveGst, new BigDecimal("2"));

        boolean isService = itemType == ItemType.SERVICE;
        BigDecimal qty = isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.openingQty());
        BigDecimal itemRate = isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.openingRate());
        if (MoneyUtils.isNegative(qty) || MoneyUtils.isNegative(itemRate)) {
            throw new AccountingValidationException("Opening Qty and Rate cannot be negative.");
        }
        BigDecimal openingValue = MoneyUtils.multiply(qty, itemRate);

        Long altUnitId = (!isService && req.alternateUnitId() != null && req.alternateUnitId() != req.unitId())
                ? req.alternateUnitId() : null;
        BigDecimal altQty = altUnitId != null ? validatePositiveOrOne(req.altUnitQty(), "Alternate unit qty") : MoneyUtils.of("1");
        BigDecimal baseQty = altUnitId != null ? validatePositiveOrOne(req.baseUnitQty(), "Base unit qty") : MoneyUtils.of("1");

        return transactionManager.executeInTransaction(conn -> {
            StockItem updated = new StockItem(
                    existing.id(), trimmed, existing.alias(), req.stockGroupId(), existing.stockGroupName(),
                    req.unitId(), existing.unitSymbol(), trimOrNull(req.hsnSacCode()),
                    taxability, effectiveGst, halfRate, halfRate, effectiveGst,
                    qty, itemRate, openingValue, existing.currentQty(), existing.currentValue(), existing.active(),
                    itemType, trimOrNull(req.skuBarcode()), altUnitId, existing.alternateUnitSymbol(), altQty, baseQty,
                    effectiveCess, MoneyUtils.scaleInternal(req.stdPurchaseRate()),
                    MoneyUtils.scaleInternal(req.stdSellingRate()),
                    isService ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(req.reorderLevel()),
                    isService ? null : req.defaultGodownId()
            );
            repository.updateItem(updated);
            StockItem reloaded = repository.findItemById(itemId).orElse(updated);

            auditLogService.record(
                    conn, "STOCK_ITEM", itemId, AuditAction.UPDATE,
                    "{\"name\":\"" + existing.name() + "\",\"openingQty\":\"" + MoneyUtils.toDbString(existing.openingQty())
                            + "\",\"openingRate\":\"" + MoneyUtils.toDbString(existing.openingRate()) + "\"}",
                    "{\"name\":\"" + reloaded.name() + "\",\"openingQty\":\"" + MoneyUtils.toDbString(reloaded.openingQty())
                            + "\",\"openingRate\":\"" + MoneyUtils.toDbString(reloaded.openingRate())
                            + "\",\"closingQty\":\"" + MoneyUtils.toDbString(reloaded.currentQty()) + "\"}",
                    "Updated stock item " + reloaded.name()
            );
            return reloaded;
        });
    }

    public int countPostedVoucherUsages(long itemId) {
        return repository.countPostedVoucherUsages(itemId);
    }

    public void deleteStockItem(long itemId) {
        StockItem existing = repository.findItemById(itemId)
                .orElseThrow(() -> new AccountingValidationException("Stock Item not found."));
        int usages = repository.countPostedVoucherUsages(itemId);
        if (usages > 0) {
            String unit = usages == 1 ? "voucher" : "vouchers";
            throw new AccountingValidationException(
                    "Cannot delete Stock Item '" + existing.name() + "': used in " + usages + " posted " + unit + ".");
        }
        transactionManager.executeVoidInTransaction(conn -> {
            repository.softDeleteItem(itemId);
            auditLogService.record(
                    conn, "STOCK_ITEM", itemId, AuditAction.DELETE,
                    "{\"name\":\"" + existing.name() + "\"}",
                    null,
                    "Soft-deleted stock item " + existing.name()
            );
        });
    }

    private static BigDecimal validatePositiveOrOne(BigDecimal value, String label) {
        BigDecimal scaled = MoneyUtils.scaleInternal(value);
        if (!MoneyUtils.isPositive(scaled)) {
            throw new AccountingValidationException(label + " must be greater than zero.");
        }
        return scaled;
    }

    private static String trimOrNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

package app.vercel.originsd.hisaboerp.features.inventory.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Application service for Inventory Masters (Stock Items, Stock Groups, Units, Godowns).
 */
public final class InventoryMasterService {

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

    public List<StockGroup> listStockGroups() {
        return repository.findAllStockGroups();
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
                .orElseGet(() -> repository.createGodown(trimmed, address));
    }

    public List<StockItem> listActiveItems() {
        return repository.findAllActiveItems();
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
                        uqcCode == null || uqcCode.isBlank() ? "OTH" : uqcCode.trim(),
                        Math.max(0, decimalPlaces)
                ));
    }

    public StockGroup getOrCreateStockGroup(String name, Long parentId) {
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Stock Group name must not be blank.");
        }
        String trimmed = name.trim();
        return repository.findAllStockGroups().stream()
                .filter(g -> g.name().equalsIgnoreCase(trimmed))
                .findFirst()
                .orElseGet(() -> repository.createStockGroup(trimmed, parentId));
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
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Stock Item name must not be blank.");
        }
        String trimmed = name.trim();
        if (repository.findItemByName(trimmed).isPresent()) {
            throw new AccountingValidationException("Stock Item already exists: " + trimmed);
        }

        BigDecimal rate = MoneyUtils.scaleInternal(gstRate);
        BigDecimal halfRate = MoneyUtils.divide(rate, new BigDecimal("2"));
        BigDecimal qty = MoneyUtils.scaleInternal(openingQty);
        BigDecimal itemRate = MoneyUtils.scaleInternal(openingRate);
        BigDecimal value = MoneyUtils.multiply(qty, itemRate);

        return transactionManager.executeInTransaction(conn -> {
            StockItem item = new StockItem(
                    0L, trimmed, null, stockGroupId, null, unitId, null,
                    hsnSacCode, taxability == null ? GstTaxability.TAXABLE : taxability,
                    rate, halfRate, halfRate, rate,
                    qty, itemRate, value, qty, value, true
            );
            StockItem created = repository.createItem(item);
            auditLogService.record(
                    conn,
                    "STOCK_ITEM",
                    created.id(),
                    AuditAction.CREATE,
                    null,
                    "{\"name\":\"" + created.name() + "\",\"hsn\":\"" + created.hsnSacCode() + "\"}",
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
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Stock Item name must not be blank.");
        }
        String trimmed = name.trim();
        repository.findItemByName(trimmed).ifPresent(dup -> {
            if (dup.id() != itemId) {
                throw new AccountingValidationException("Another Stock Item named '" + trimmed + "' already exists.");
            }
        });
        BigDecimal rate = MoneyUtils.scaleInternal(gstRate);
        BigDecimal halfRate = MoneyUtils.divide(rate, new BigDecimal("2"));

        return transactionManager.executeInTransaction(conn -> {
            StockItem updated = new StockItem(
                    existing.id(), trimmed, existing.alias(), existing.stockGroupId(), existing.stockGroupName(),
                    unitId, existing.unitSymbol(), hsnSacCode,
                    taxability == null ? existing.gstTaxability() : taxability,
                    rate, halfRate, halfRate, rate,
                    existing.openingQty(), existing.openingRate(), existing.openingValue(),
                    existing.currentQty(), existing.currentValue(), existing.active()
            );
            repository.updateItem(updated);
            auditLogService.record(
                    conn, "STOCK_ITEM", itemId, AuditAction.UPDATE,
                    "{\"name\":\"" + existing.name() + "\"}",
                    "{\"name\":\"" + updated.name() + "\"}",
                    "Updated stock item " + updated.name()
            );
            return repository.findItemById(itemId).orElse(updated);
        });
    }

    public void deleteStockItem(long itemId) {
        StockItem existing = repository.findItemById(itemId)
                .orElseThrow(() -> new AccountingValidationException("Stock Item not found."));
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
}

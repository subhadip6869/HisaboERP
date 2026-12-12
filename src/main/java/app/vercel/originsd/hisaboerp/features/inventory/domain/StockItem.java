package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Pure domain entity for an Inventory Stock Item (Goods or Service) with HSN/SAC,
 * GST &amp; Cess rates, Alternate Unit conversion, Standard Rates, and Reorder Level.
 */
public record StockItem(
        long id,
        String name,
        String alias,
        Long stockGroupId,
        String stockGroupName,
        long unitId,
        String unitSymbol,
        String hsnSacCode,
        GstTaxability gstTaxability,
        BigDecimal gstRate,
        BigDecimal cgstRate,
        BigDecimal sgstRate,
        BigDecimal igstRate,
        BigDecimal openingQty,
        BigDecimal openingRate,
        BigDecimal openingValue,
        BigDecimal currentQty,
        BigDecimal currentValue,
        boolean active,
        ItemType itemType,
        String skuBarcode,
        Long alternateUnitId,
        String alternateUnitSymbol,
        BigDecimal altUnitQty,
        BigDecimal baseUnitQty,
        BigDecimal cessRate,
        BigDecimal stdPurchaseRate,
        BigDecimal stdSellingRate,
        BigDecimal reorderLevel,
        Long defaultGodownId
) {
    public StockItem(
            long id,
            String name,
            String alias,
            Long stockGroupId,
            String stockGroupName,
            long unitId,
            String unitSymbol,
            String hsnSacCode,
            GstTaxability gstTaxability,
            BigDecimal gstRate,
            BigDecimal cgstRate,
            BigDecimal sgstRate,
            BigDecimal igstRate,
            BigDecimal openingQty,
            BigDecimal openingRate,
            BigDecimal openingValue,
            BigDecimal currentQty,
            BigDecimal currentValue,
            boolean active
    ) {
        this(
                id, name, alias, stockGroupId, stockGroupName, unitId, unitSymbol,
                hsnSacCode, gstTaxability, gstRate, cgstRate, sgstRate, igstRate,
                openingQty, openingRate, openingValue, currentQty, currentValue, active,
                ItemType.GOODS, null, null, null, BigDecimal.ONE, BigDecimal.ONE,
                MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, null
        );
    }

    public StockItem {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Stock Item name must not be blank");
        }
        if (unitId <= 0) {
            throw new IllegalArgumentException("Stock Item must have a valid Unit of Measure");
        }
        Objects.requireNonNull(gstTaxability, "gstTaxability must not be null");
        if (itemType == null) {
            itemType = ItemType.GOODS;
        }
        gstRate = MoneyUtils.scaleInternal(gstRate);
        cgstRate = MoneyUtils.scaleInternal(cgstRate);
        sgstRate = MoneyUtils.scaleInternal(sgstRate);
        igstRate = MoneyUtils.scaleInternal(igstRate);
        openingQty = MoneyUtils.scaleInternal(openingQty);
        openingRate = MoneyUtils.scaleInternal(openingRate);
        openingValue = MoneyUtils.scaleInternal(openingValue);
        currentQty = MoneyUtils.scaleInternal(currentQty);
        currentValue = MoneyUtils.scaleInternal(currentValue);
        altUnitQty = altUnitQty == null || !MoneyUtils.isPositive(altUnitQty)
                ? MoneyUtils.of("1") : MoneyUtils.scaleInternal(altUnitQty);
        baseUnitQty = baseUnitQty == null || !MoneyUtils.isPositive(baseUnitQty)
                ? MoneyUtils.of("1") : MoneyUtils.scaleInternal(baseUnitQty);
        cessRate = MoneyUtils.scaleInternal(cessRate);
        stdPurchaseRate = MoneyUtils.scaleInternal(stdPurchaseRate);
        stdSellingRate = MoneyUtils.scaleInternal(stdSellingRate);
        reorderLevel = MoneyUtils.scaleInternal(reorderLevel);
    }

    public boolean isService() {
        return itemType == ItemType.SERVICE;
    }

    public boolean isLowStock() {
        return !isService()
                && MoneyUtils.isPositive(reorderLevel)
                && currentQty.compareTo(reorderLevel) <= 0;
    }

    public BigDecimal weightedAverageCost() {
        if (MoneyUtils.isPositive(currentQty)) {
            return MoneyUtils.divide(currentValue, currentQty);
        }
        return openingRate;
    }
}

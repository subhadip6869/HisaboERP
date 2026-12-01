package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Pure domain entity for an Inventory Stock Item with HSN/SAC & GST rates.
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
        boolean active
) {
    public StockItem {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Stock Item name must not be blank");
        }
        if (unitId <= 0) {
            throw new IllegalArgumentException("Stock Item must have a valid Unit of Measure");
        }
        Objects.requireNonNull(gstTaxability, "gstTaxability must not be null");
        gstRate = MoneyUtils.scaleInternal(gstRate);
        cgstRate = MoneyUtils.scaleInternal(cgstRate);
        sgstRate = MoneyUtils.scaleInternal(sgstRate);
        igstRate = MoneyUtils.scaleInternal(igstRate);
        openingQty = MoneyUtils.scaleInternal(openingQty);
        openingRate = MoneyUtils.scaleInternal(openingRate);
        openingValue = MoneyUtils.scaleInternal(openingValue);
        currentQty = MoneyUtils.scaleInternal(currentQty);
        currentValue = MoneyUtils.scaleInternal(currentValue);
    }
}

package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;

/**
 * Pure domain entity for hierarchical Stock Groups with optional default HSN/SAC and GST rate.
 */
public record StockGroup(
        long id,
        String name,
        Long parentId,
        boolean shouldQuantitiesBeAdded,
        String defaultHsnSac,
        BigDecimal defaultGstRate,
        boolean systemDefault
) {
    public StockGroup(long id, String name, Long parentId, boolean shouldQuantitiesBeAdded) {
        this(id, name, parentId, shouldQuantitiesBeAdded, null, MoneyUtils.ZERO,
                "Primary".equalsIgnoreCase(name));
    }

    public StockGroup {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Stock Group name must not be blank");
        }
        defaultGstRate = MoneyUtils.scaleInternal(defaultGstRate);
    }
}

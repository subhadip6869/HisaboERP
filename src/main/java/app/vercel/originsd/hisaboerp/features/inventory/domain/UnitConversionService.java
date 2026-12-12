package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure Java domain service (zero JavaFX/SQL imports) converting quantities and unit rates
 * between Primary (Base) Units and Alternate Units using exact {@link BigDecimal} precision.
 */
public final class UnitConversionService {

    private UnitConversionService() {
    }

    /**
     * Converts {@code billedQty} expressed in {@code billedUnitId} into the item's Base/Primary Unit quantity.
     * Example: if 1 Box = 12 Pcs and user bills 2.5 Box, returns 30.0000 Pcs.
     */
    public static BigDecimal toBaseQty(BigDecimal billedQty, Long billedUnitId, StockItem item) {
        Objects.requireNonNull(item, "item must not be null");
        BigDecimal qty = MoneyUtils.scaleInternal(billedQty);
        if (billedUnitId == null || billedUnitId == item.unitId()) {
            return qty;
        }
        if (item.alternateUnitId() != null && billedUnitId.equals(item.alternateUnitId())) {
            if (!MoneyUtils.isPositive(item.altUnitQty()) || !MoneyUtils.isPositive(item.baseUnitQty())) {
                throw new AccountingValidationException("Invalid unit conversion ratio for '" + item.name() + "'.");
            }
            // baseQty = (billedQty * baseUnitQty) / altUnitQty
            return MoneyUtils.divide(qty.multiply(item.baseUnitQty()), item.altUnitQty());
        }
        throw new AccountingValidationException(
                "Selected unit does not match Primary or Alternate unit of '" + item.name() + "'.");
    }

    /**
     * Converts a Base Unit quantity into the target unit ({@code targetUnitId}).
     */
    public static BigDecimal fromBaseQty(BigDecimal baseQty, Long targetUnitId, StockItem item) {
        Objects.requireNonNull(item, "item must not be null");
        BigDecimal qty = MoneyUtils.scaleInternal(baseQty);
        if (targetUnitId == null || targetUnitId == item.unitId()) {
            return qty;
        }
        if (item.alternateUnitId() != null && targetUnitId.equals(item.alternateUnitId())) {
            return MoneyUtils.divide(qty.multiply(item.altUnitQty()), item.baseUnitQty());
        }
        throw new AccountingValidationException(
                "Target unit does not match Primary or Alternate unit of '" + item.name() + "'.");
    }

    /**
     * Converts a Base-Unit price/rate (e.g. ₹100 / Pc) into the rate per {@code billedUnitId}
     * (e.g. ₹1,200 / Box when 1 Box = 12 Pcs).
     */
    public static BigDecimal convertRateForUnit(BigDecimal baseUnitRate, Long billedUnitId, StockItem item) {
        Objects.requireNonNull(item, "item must not be null");
        BigDecimal rate = MoneyUtils.scaleInternal(baseUnitRate);
        if (billedUnitId == null || billedUnitId == item.unitId() || MoneyUtils.isZero(rate)) {
            return rate;
        }
        if (item.alternateUnitId() != null && billedUnitId.equals(item.alternateUnitId())) {
            return MoneyUtils.divide(rate.multiply(item.baseUnitQty()), item.altUnitQty());
        }
        return rate;
    }

    /**
     * Formats Base Unit quantity with its Alternate Unit equivalent when configured,
     * e.g. "60 Pcs (5 Box)" or "30.00 Pcs (2.50 Box)".
     */
    public static String formatDualUnitQty(BigDecimal baseQty, StockItem item) {
        Objects.requireNonNull(item, "item must not be null");
        BigDecimal scaledBase = MoneyUtils.scaleInternal(baseQty);
        String baseStr = formatCompact(scaledBase) + " " + safeSymbol(item.unitSymbol());
        if (item.alternateUnitId() == null || item.alternateUnitSymbol() == null
                || item.alternateUnitSymbol().isBlank() || MoneyUtils.isZero(scaledBase)) {
            return baseStr;
        }
        BigDecimal altQty = fromBaseQty(scaledBase, item.alternateUnitId(), item);
        return baseStr + " (" + formatCompact(altQty) + " " + item.alternateUnitSymbol() + ")";
    }

    public static List<UnitOfMeasure> allowedUnitsForItem(StockItem item, List<UnitOfMeasure> allUnits) {
        if (item == null || allUnits == null) {
            return List.of();
        }
        List<UnitOfMeasure> allowed = new ArrayList<>(2);
        for (UnitOfMeasure u : allUnits) {
            if (u.id() == item.unitId()) {
                allowed.add(u);
                break;
            }
        }
        if (item.alternateUnitId() != null) {
            for (UnitOfMeasure u : allUnits) {
                if (u.id() == item.alternateUnitId() && allowed.stream().noneMatch(a -> a.id() == u.id())) {
                    allowed.add(u);
                    break;
                }
            }
        }
        return allowed;
    }

    private static String formatCompact(BigDecimal val) {
        BigDecimal display = MoneyUtils.scaleDisplay(val);
        BigDecimal stripped = display.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return stripped.toPlainString();
        }
        return display.toPlainString();
    }

    private static String safeSymbol(String symbol) {
        return symbol == null ? "" : symbol;
    }
}

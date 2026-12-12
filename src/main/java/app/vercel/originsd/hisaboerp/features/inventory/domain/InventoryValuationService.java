package app.vercel.originsd.hisaboerp.features.inventory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.List;

/**
 * Pure Java Weighted Average Cost (WAC) inventory valuation engine (zero JavaFX/SQL imports).
 * Computes Opening, Inwards, Outwards, Closing Quantity, Weighted Average Cost, and Closing Value
 * from Opening Stock + all POSTED movements with exact {@link BigDecimal} scale-4 precision.
 */
public final class InventoryValuationService {

    public record StockMovement(boolean inward, BigDecimal quantity, BigDecimal amount) {
        public StockMovement {
            quantity = MoneyUtils.scaleInternal(quantity);
            amount = MoneyUtils.scaleInternal(amount);
        }
    }

    public record ValuationResult(
            BigDecimal openingQty,
            BigDecimal openingValue,
            BigDecimal inwardQty,
            BigDecimal inwardValue,
            BigDecimal outwardQty,
            BigDecimal outwardValue,
            BigDecimal closingQty,
            BigDecimal weightedAvgCost,
            BigDecimal closingValue
    ) {
    }

    private InventoryValuationService() {
    }

    /**
     * Evaluates Weighted Average Cost across Opening Stock and POSTED movements.
     * <p>
     * Invariant: when {@code outwardQty == 0}, {@code closingValue} equals exact
     * {@code openingValue + inwardValue} with zero division/rounding drift.
     */
    public static ValuationResult evaluate(
            BigDecimal openingQty,
            BigDecimal openingRate,
            BigDecimal openingValue,
            List<StockMovement> postedMovements
    ) {
        BigDecimal opQty = MoneyUtils.scaleInternal(openingQty);
        BigDecimal opRate = MoneyUtils.scaleInternal(openingRate);
        BigDecimal opVal = MoneyUtils.isPositive(openingValue)
                ? MoneyUtils.scaleInternal(openingValue)
                : MoneyUtils.multiply(opQty, opRate);

        BigDecimal inQty = MoneyUtils.ZERO;
        BigDecimal inVal = MoneyUtils.ZERO;
        BigDecimal outQty = MoneyUtils.ZERO;
        BigDecimal outVal = MoneyUtils.ZERO;

        if (postedMovements != null) {
            for (StockMovement m : postedMovements) {
                if (m == null) {
                    continue;
                }
                if (m.inward()) {
                    inQty = MoneyUtils.add(inQty, m.quantity());
                    inVal = MoneyUtils.add(inVal, m.amount());
                } else {
                    outQty = MoneyUtils.add(outQty, m.quantity());
                    outVal = MoneyUtils.add(outVal, m.amount());
                }
            }
        }

        BigDecimal totalAvailableQty = MoneyUtils.add(opQty, inQty);
        BigDecimal totalAvailableVal = MoneyUtils.add(opVal, inVal);
        BigDecimal weightedAvgCost = MoneyUtils.isPositive(totalAvailableQty)
                ? MoneyUtils.divide(totalAvailableVal, totalAvailableQty)
                : opRate;

        BigDecimal closingQty = MoneyUtils.subtract(totalAvailableQty, outQty);
        BigDecimal closingValue;
        if (MoneyUtils.isZero(outQty)) {
            closingValue = totalAvailableVal;
        } else if (MoneyUtils.isZero(closingQty)) {
            closingValue = MoneyUtils.ZERO;
        } else {
            closingValue = MoneyUtils.multiply(closingQty, weightedAvgCost);
        }

        return new ValuationResult(
                opQty,
                opVal,
                inQty,
                inVal,
                outQty,
                outVal,
                closingQty,
                weightedAvgCost,
                closingValue
        );
    }
}

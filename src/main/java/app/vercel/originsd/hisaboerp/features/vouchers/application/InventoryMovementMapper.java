package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pure domain mapper transforming invoice item lines and Stock Journal consumption/production
 * entries into {@link VoucherInventoryEntry} stock movements, calculating effective manufacturing
 * unit costs and detecting negative stock conditions.
 */
public final class InventoryMovementMapper {

    public record StockAvailabilityCheck(
            boolean negativeStock,
            BigDecimal availableQty,
            BigDecimal requestedOutQty,
            BigDecimal projectedQty
    ) {
    }

    private InventoryMovementMapper() {
    }

    public static MovementType movementTypeFor(VoucherParentType voucherType) {
        Objects.requireNonNull(voucherType, "voucherType must not be null");
        return switch (voucherType) {
            case PURCHASE, CREDIT_NOTE -> MovementType.IN;
            case SALES, DEBIT_NOTE -> MovementType.OUT;
            default -> throw new IllegalArgumentException(
                    "Voucher type does not have a single fixed movement direction: " + voucherType);
        };
    }

    public static List<VoucherInventoryEntry> fromInvoiceItemLines(
            VoucherParentType voucherType,
            List<VoucherItemLine> itemLines
    ) {
        return fromInvoiceItemLines(voucherType, itemLines, Set.of());
    }

    public static List<VoucherInventoryEntry> fromInvoiceItemLines(
            VoucherParentType voucherType,
            List<VoucherItemLine> itemLines,
            Set<Long> serviceItemIds
    ) {
        if (itemLines == null || itemLines.isEmpty()) {
            return List.of();
        }
        MovementType movementType = movementTypeFor(voucherType);
        List<VoucherInventoryEntry> movements = new ArrayList<>();
        int lineNo = 1;
        for (VoucherItemLine line : itemLines) {
            if (line == null || line.lineKind() != VoucherItemLine.LineKind.ITEM || line.stockItemId() == null) {
                continue;
            }
            if (serviceItemIds != null && serviceItemIds.contains(line.stockItemId())) {
                continue;
            }
            BigDecimal movementBaseQty = MoneyUtils.isPositive(line.baseQty()) ? line.baseQty() : line.quantity();
            if (!MoneyUtils.isPositive(movementBaseQty)) {
                throw new AccountingValidationException(
                        "Item '" + line.itemName() + "' quantity must be greater than zero.");
            }
            movements.add(new VoucherInventoryEntry(
                    0L,
                    lineNo++,
                    line.stockItemId(),
                    line.itemName(),
                    line.godownId(),
                    movementType,
                    movementBaseQty,
                    line.rate(),
                    line.discountPercent(),
                    line.taxableAmount(),
                    line.hsnSacCode(),
                    line.gstRate(),
                    line.cgstAmount(),
                    line.sgstAmount(),
                    line.igstAmount()
            ));
        }
        return List.copyOf(movements);
    }

    /**
     * Computes effective unit cost for produced goods in a Manufacturing Stock Journal:
     * total consumption value divided by total produced quantity.
     */
    public static BigDecimal computeEffectiveProductionRate(
            BigDecimal totalConsumptionValue,
            BigDecimal totalProductionQuantity
    ) {
        BigDecimal consumed = MoneyUtils.scaleInternal(totalConsumptionValue);
        BigDecimal produced = MoneyUtils.scaleInternal(totalProductionQuantity);
        if (!MoneyUtils.isPositive(produced)) {
            throw new AccountingValidationException("Produced quantity must be greater than zero.");
        }
        return MoneyUtils.divide(consumed, produced);
    }

    public static StockAvailabilityCheck checkNegativeStock(StockItem item, BigDecimal outwardQty) {
        Objects.requireNonNull(item, "item must not be null");
        BigDecimal available = MoneyUtils.scaleInternal(item.currentQty());
        BigDecimal requested = MoneyUtils.scaleInternal(outwardQty);
        BigDecimal projected = MoneyUtils.subtract(available, requested);
        return new StockAvailabilityCheck(
                MoneyUtils.isNegative(projected),
                available,
                requested,
                projected
        );
    }
}

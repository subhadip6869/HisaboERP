package app.vercel.originsd.hisaboerp.core.accounting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java projection engine (zero JavaFX or SQL imports) implementing:
 * <ul>
 *   <li>Baseline-Exclusion projection for Alter/Edit mode ({@code BaseBalance + DraftLines})</li>
 *   <li>Multi-line same-ledger aggregation</li>
 *   <li>Inventory available-quantity projection</li>
 *   <li>Consistent presentation strings for Create vs Alter mode</li>
 * </ul>
 */
public final class BalanceProjectionEngine {

    public record DraftLedgerLine(long ledgerId, DrCr side, BigDecimal amount) {
        public DraftLedgerLine {
            Objects.requireNonNull(side, "side must not be null");
            amount = MoneyUtils.scaleInternal(amount);
        }

        public SignedAmount toSignedAmount() {
            return SignedAmount.of(amount, side);
        }
    }

    public record LedgerProjection(
            SignedAmount savedBalance,
            SignedAmount baseBalance,
            SignedAmount draftDelta,
            SignedAmount projectedClosing
    ) {
        public boolean hasDraftEffect() {
            return !draftDelta.isZero();
        }
    }

    public record StockProjection(
            BigDecimal baseAvailableQty,
            BigDecimal draftOutwardQty,
            BigDecimal draftInwardQty,
            BigDecimal projectedQty,
            boolean negativeStock
    ) {
    }

    private BalanceProjectionEngine() {
    }

    /**
     * Aggregates all draft lines for {@code ledgerId} and projects closing balance over {@code baseBalance}.
     */
    public static LedgerProjection projectLedger(
            SignedAmount savedBalance,
            SignedAmount baseBalance,
            List<DraftLedgerLine> allDraftLines,
            long ledgerId
    ) {
        SignedAmount safeSaved = savedBalance != null ? savedBalance : SignedAmount.ZERO;
        SignedAmount safeBase = baseBalance != null ? baseBalance : SignedAmount.ZERO;
        SignedAmount delta = SignedAmount.ZERO;

        if (allDraftLines != null && ledgerId > 0) {
            for (DraftLedgerLine line : allDraftLines) {
                if (line != null && line.ledgerId() == ledgerId && MoneyUtils.isPositive(line.amount())) {
                    delta = delta.add(line.toSignedAmount());
                }
            }
        }
        SignedAmount closing = safeBase.add(delta);
        return new LedgerProjection(safeSaved, safeBase, delta, closing);
    }

    /**
     * Formats the live ledger balance hint for Create vs Alter mode.
     * In Alter mode, displays both the saved DB balance and the post-update projected balance.
     */
    public static String formatLedgerBalanceHint(LedgerProjection projection, boolean alterMode) {
        Objects.requireNonNull(projection, "projection must not be null");
        String savedText = "₹ " + projection.savedBalance().formatWithDrCrOrZero();
        String closingText = "₹ " + projection.projectedClosing().formatWithDrCrOrZero();

        if (alterMode) {
            return "Cur Bal (Saved): " + savedText + "   |   After Update: " + closingText;
        }
        if (projection.hasDraftEffect()) {
            return "Cur Bal: " + savedText + "   →   Closing: " + closingText;
        }
        return "Cur Bal: " + savedText;
    }

    /**
     * Projects stock quantity from a baseline (excluding the voucher being edited) plus draft movements.
     */
    public static StockProjection projectStock(
            BigDecimal baseAvailableQty,
            BigDecimal draftOutwardQty,
            BigDecimal draftInwardQty
    ) {
        BigDecimal base = MoneyUtils.scaleInternal(baseAvailableQty);
        BigDecimal out = MoneyUtils.scaleInternal(draftOutwardQty);
        BigDecimal in = MoneyUtils.scaleInternal(draftInwardQty);
        BigDecimal projected = MoneyUtils.subtract(MoneyUtils.add(base, in), out);
        return new StockProjection(base, out, in, projected, MoneyUtils.isNegative(projected));
    }
}

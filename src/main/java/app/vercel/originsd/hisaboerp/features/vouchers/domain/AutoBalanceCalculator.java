package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain calculator (zero UI dependencies) computing live double-entry totals,
 * next-row default side, remaining balancing difference, and dynamic recalculation
 * after partial splits or edits to earlier rows using exact {@link BigDecimal} math.
 */
public final class AutoBalanceCalculator {

    public record BalanceLine(DrCr side, BigDecimal amount, boolean manualLock) {
        public BalanceLine {
            Objects.requireNonNull(side, "side must not be null");
            amount = amount == null ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(amount);
        }

        public static BalanceLine unlocked(DrCr side, BigDecimal amount) {
            return new BalanceLine(side, amount, false);
        }

        public static BalanceLine locked(DrCr side, BigDecimal amount) {
            return new BalanceLine(side, amount, true);
        }
    }

    public record AutoBalanceState(
            BigDecimal totalDebit,
            BigDecimal totalCredit,
            BigDecimal remainingDifference,
            DrCr nextRowSide,
            boolean balanced,
            boolean hasPositiveTotal
    ) {
    }

    public record ProjectedBalance(
            BigDecimal balance,
            DrCr side
    ) {
    }

    private AutoBalanceCalculator() {
    }

    /**
     * Computes a ledger's projected closing balance after applying a pending Dr/Cr entry amount.
     */
    public static ProjectedBalance calculateProjectedBalance(
            BigDecimal currentBalance,
            DrCr currentSide,
            DrCr entrySide,
            BigDecimal entryAmount
    ) {
        Objects.requireNonNull(currentSide, "currentSide must not be null");
        Objects.requireNonNull(entrySide, "entrySide must not be null");
        BigDecimal cur = MoneyUtils.scaleInternal(currentBalance);
        BigDecimal amt = MoneyUtils.scaleInternal(entryAmount);
        BigDecimal signedCurrent = currentSide == DrCr.DR ? cur : cur.negate();
        BigDecimal delta = entrySide == DrCr.DR ? amt : amt.negate();
        BigDecimal updated = MoneyUtils.add(signedCurrent, delta);
        DrCr newSide = updated.signum() >= 0 ? DrCr.DR : DrCr.CR;
        return new ProjectedBalance(updated.abs(), newSide);
    }

    public static boolean isBalancedAndPositive(List<BalanceLine> lines) {
        AutoBalanceState state = calculateState(lines, DrCr.DR);
        return state.balanced() && state.hasPositiveTotal();
    }

    public static AutoBalanceState calculateState(List<BalanceLine> lines, DrCr defaultStartingSide) {
        Objects.requireNonNull(defaultStartingSide, "defaultStartingSide must not be null");
        BigDecimal totalDr = MoneyUtils.ZERO;
        BigDecimal totalCr = MoneyUtils.ZERO;

        if (lines != null) {
            for (BalanceLine line : lines) {
                if (line == null || !MoneyUtils.isPositive(line.amount())) {
                    continue;
                }
                if (line.side() == DrCr.DR) {
                    totalDr = MoneyUtils.add(totalDr, line.amount());
                } else {
                    totalCr = MoneyUtils.add(totalCr, line.amount());
                }
            }
        }

        BigDecimal signedDiff = MoneyUtils.subtract(totalDr, totalCr);
        int cmp = signedDiff.compareTo(MoneyUtils.ZERO);
        boolean hasPositive = MoneyUtils.isPositive(totalDr) || MoneyUtils.isPositive(totalCr);

        if (!hasPositive) {
            return new AutoBalanceState(
                    MoneyUtils.ZERO,
                    MoneyUtils.ZERO,
                    MoneyUtils.ZERO,
                    defaultStartingSide,
                    false,
                    false
            );
        }

        if (cmp == 0) {
            return new AutoBalanceState(
                    totalDr,
                    totalCr,
                    MoneyUtils.ZERO,
                    defaultStartingSide.opposite(),
                    true,
                    true
            );
        }

        DrCr nextSide = cmp > 0 ? DrCr.CR : DrCr.DR;
        return new AutoBalanceState(
                totalDr,
                totalCr,
                signedDiff.abs(),
                nextSide,
                false,
                true
        );
    }

    /**
     * Dynamically recalculates a trailing unlocked balancing row when an earlier row is edited.
     * If the final row is NOT manually locked and there are prior rows above it, its side and
     * amount are updated to match the exact remaining imbalance of all rows preceding it (or zero
     * if preceding rows already balance). Manually locked rows are never overwritten.
     */
    public static List<BalanceLine> recalculateAfterEdit(
            List<BalanceLine> lines,
            int editedIndex,
            DrCr defaultStartingSide
    ) {
        Objects.requireNonNull(lines, "lines must not be null");
        Objects.requireNonNull(defaultStartingSide, "defaultStartingSide must not be null");
        if (lines.size() < 2) {
            return List.copyOf(lines);
        }

        int lastIndex = lines.size() - 1;
        BalanceLine trailing = lines.get(lastIndex);
        if (editedIndex >= lastIndex || trailing.manualLock()) {
            return List.copyOf(lines);
        }

        List<BalanceLine> preceding = lines.subList(0, lastIndex);
        AutoBalanceState precedingState = calculateState(preceding, defaultStartingSide);

        List<BalanceLine> updated = new ArrayList<>(lines);
        if (!precedingState.hasPositiveTotal() || precedingState.balanced()) {
            updated.set(lastIndex, BalanceLine.unlocked(precedingState.nextRowSide(), MoneyUtils.ZERO));
        } else {
            updated.set(lastIndex, BalanceLine.unlocked(
                    precedingState.nextRowSide(),
                    precedingState.remainingDifference()
            ));
        }
        return List.copyOf(updated);
    }
}

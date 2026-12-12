package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure domain service (zero JavaFX imports) for:
 * <ul>
 *   <li>Recalculating Current Balance from Opening Balance + Posted Voucher Debits - Credits</li>
 *   <li>Computing Chart of Accounts Opening Balance totals and Dr/Cr net difference</li>
 *   <li>Classifying Account Groups (including custom sub-groups) for adaptive ledger workflows</li>
 * </ul>
 */
public final class OpeningBalanceReconciler {

    public enum LedgerFormCategory {
        PARTY,
        BANK,
        TAX,
        REVENUE_EXPENSE,
        GENERAL
    }

    public record BalanceResult(BigDecimal balance, DrCr side) {
        public BalanceResult {
            balance = MoneyUtils.scaleInternal(balance);
            Objects.requireNonNull(side, "side must not be null");
        }

        public BigDecimal signedDrPositive() {
            return side == DrCr.CR ? balance.negate() : balance;
        }
    }

    public record OpeningBalanceEntry(BigDecimal amount, DrCr side) {
        public OpeningBalanceEntry {
            amount = MoneyUtils.scaleInternal(amount);
            Objects.requireNonNull(side, "side must not be null");
        }
    }

    /**
     * Aggregated Opening Balance reconciliation across active ledgers.
     *
     * @param totalOpeningDr sum of all Dr opening balances
     * @param totalOpeningCr sum of all Cr opening balances
     * @param netDifference  absolute difference |totalOpeningDr - totalOpeningCr|
     * @param excessSide     side holding the larger total (DR if Dr &gt; Cr, CR if Cr &gt; Dr, DR when zero)
     */
    public record OpeningBalanceSummary(
            BigDecimal totalOpeningDr,
            BigDecimal totalOpeningCr,
            BigDecimal netDifference,
            DrCr excessSide
    ) {
        public boolean isBalanced() {
            return MoneyUtils.isZero(netDifference);
        }

        /**
         * Returns the balancing side needed to tally Dr and Cr in Trial Balance / Balance Sheet.
         */
        public DrCr balancingSide() {
            return excessSide == DrCr.DR ? DrCr.CR : DrCr.DR;
        }
    }

    private OpeningBalanceReconciler() {
    }

    /**
     * Recalculates a ledger's exact closing/current balance using BigDecimal arithmetic:
     * {@code signedOpening + totalPostedDebits - totalPostedCredits}.
     */
    public static BalanceResult recalculateCurrentBalance(
            BigDecimal openingBalance,
            DrCr openingType,
            BigDecimal totalPostedDebits,
            BigDecimal totalPostedCredits
    ) {
        DrCr safeOpeningType = openingType != null ? openingType : DrCr.DR;
        BigDecimal scaledOpening = MoneyUtils.scaleInternal(openingBalance);
        BigDecimal scaledDr = MoneyUtils.scaleInternal(totalPostedDebits);
        BigDecimal scaledCr = MoneyUtils.scaleInternal(totalPostedCredits);

        BigDecimal signedOpening = safeOpeningType == DrCr.CR ? scaledOpening.negate() : scaledOpening;
        BigDecimal signedCurrent = MoneyUtils.subtract(MoneyUtils.add(signedOpening, scaledDr), scaledCr);

        if (signedCurrent.signum() > 0) {
            return new BalanceResult(signedCurrent, DrCr.DR);
        }
        if (signedCurrent.signum() < 0) {
            return new BalanceResult(signedCurrent.abs(), DrCr.CR);
        }
        return new BalanceResult(MoneyUtils.ZERO, safeOpeningType);
    }

    /**
     * Computes Total Opening Dr, Total Opening Cr, and Difference in Opening Balances across ledgers.
     */
    public static OpeningBalanceSummary reconcileLedgers(List<Ledger> ledgers) {
        if (ledgers == null || ledgers.isEmpty()) {
            return new OpeningBalanceSummary(MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, DrCr.DR);
        }
        List<OpeningBalanceEntry> entries = ledgers.stream()
                .filter(Ledger::active)
                .map(l -> new OpeningBalanceEntry(l.openingBalance(), l.openingBalanceType()))
                .toList();
        return reconcileEntries(entries);
    }

    public static OpeningBalanceSummary reconcileEntries(List<OpeningBalanceEntry> entries) {
        BigDecimal totalDr = MoneyUtils.ZERO;
        BigDecimal totalCr = MoneyUtils.ZERO;
        if (entries != null) {
            for (OpeningBalanceEntry entry : entries) {
                if (entry == null || MoneyUtils.isZero(entry.amount())) {
                    continue;
                }
                if (entry.side() == DrCr.DR) {
                    totalDr = MoneyUtils.add(totalDr, entry.amount());
                } else {
                    totalCr = MoneyUtils.add(totalCr, entry.amount());
                }
            }
        }
        BigDecimal signedDiff = MoneyUtils.subtract(totalDr, totalCr);
        DrCr excess = signedDiff.signum() < 0 ? DrCr.CR : DrCr.DR;
        return new OpeningBalanceSummary(totalDr, totalCr, signedDiff.abs(), excess);
    }

    /**
     * Returns true when a group belongs to Profit &amp; Loss (Income/Expense) where FY opening balances
     * are normally zero unless migrating mid-year.
     */
    public static boolean isNominalPnlGroup(AccountGroup group) {
        return group != null
                && (group.nature() == AccountNature.INCOME || group.nature() == AccountNature.EXPENSE);
    }

    /**
     * Walks the Account Group parent chain (supporting custom sub-groups) to select the right UI/domain section.
     */
    public static LedgerFormCategory resolveFormCategory(AccountGroup group, Map<Long, AccountGroup> groupsById) {
        if (group == null) {
            return LedgerFormCategory.GENERAL;
        }
        Set<Long> visited = new HashSet<>();
        AccountGroup current = group;
        while (current != null && visited.add(current.id())) {
            String name = current.name().trim();
            if ("Sundry Debtors".equalsIgnoreCase(name) || "Sundry Creditors".equalsIgnoreCase(name)) {
                return LedgerFormCategory.PARTY;
            }
            if ("Bank Accounts".equalsIgnoreCase(name) || "Bank OD A/c".equalsIgnoreCase(name)) {
                return LedgerFormCategory.BANK;
            }
            if ("Duties & Taxes".equalsIgnoreCase(name)) {
                return LedgerFormCategory.TAX;
            }
            if ("Sales Accounts".equalsIgnoreCase(name)
                    || "Purchase Accounts".equalsIgnoreCase(name)
                    || "Direct Expenses".equalsIgnoreCase(name)
                    || "Indirect Expenses".equalsIgnoreCase(name)
                    || "Direct Incomes".equalsIgnoreCase(name)
                    || "Indirect Incomes".equalsIgnoreCase(name)) {
                return LedgerFormCategory.REVENUE_EXPENSE;
            }
            current = current.parentId() != null && groupsById != null
                    ? groupsById.get(current.parentId())
                    : null;
        }
        if (isNominalPnlGroup(group)) {
            return LedgerFormCategory.REVENUE_EXPENSE;
        }
        return LedgerFormCategory.GENERAL;
    }
}

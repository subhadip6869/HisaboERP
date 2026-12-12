package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.DraftLedgerLine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.LedgerProjection;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherFormController.VoucherShellContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Shared presentation helper for all 5 specialized voucher body controllers:
 * computes baseline-excluded ledger projections (with multi-line aggregation)
 * and baseline-excluded available stock quantities using {@link BalanceProjectionEngine}.
 */
public final class VoucherBalancePreviewHelper {

    private VoucherBalancePreviewHelper() {
    }

    public static LedgerProjection computeProjection(
            VoucherShellContext shell,
            Map<Long, SignedAmount> baseBalanceCache,
            Ledger ledger,
            List<DraftLedgerLine> allDraftLines
    ) {
        SignedAmount saved = SignedAmount.of(ledger.currentBalance(), ledger.currentBalanceType());
        Long excludeId = shell != null && shell.editingVoucherIdSupplier() != null
                ? shell.editingVoucherIdSupplier().get()
                : null;
        SignedAmount base = baseBalanceCache.computeIfAbsent(ledger.id(), id -> {
            if (excludeId == null || shell == null || shell.appContext() == null) {
                return saved;
            }
            return shell.appContext().createLedgerQueryRepository()
                    .map(repo -> repo.getLedgerBalance(id, null, excludeId))
                    .orElse(saved);
        });
        return BalanceProjectionEngine.projectLedger(saved, base, allDraftLines, ledger.id());
    }

    public static String formatHint(VoucherShellContext shell, LedgerProjection projection) {
        Long excludeId = shell != null && shell.editingVoucherIdSupplier() != null
                ? shell.editingVoucherIdSupplier().get()
                : null;
        return BalanceProjectionEngine.formatLedgerBalanceHint(projection, excludeId != null);
    }

    public static BigDecimal getBaseAvailableStock(
            VoucherShellContext shell,
            Map<String, BigDecimal> baseStockCache,
            StockItem item,
            Long godownId
    ) {
        Long excludeId = shell != null && shell.editingVoucherIdSupplier() != null
                ? shell.editingVoucherIdSupplier().get()
                : null;
        String cacheKey = item.id() + ":" + (godownId == null ? "ALL" : godownId) + ":" + (excludeId == null ? "NEW" : excludeId);
        return baseStockCache.computeIfAbsent(cacheKey, k -> {
            if (excludeId == null && godownId == null) {
                return MoneyUtils.scaleInternal(item.currentQty());
            }
            if (shell == null || shell.appContext() == null) {
                return MoneyUtils.scaleInternal(item.currentQty());
            }
            return shell.appContext().createStockItemRepository()
                    .map(repo -> repo.getAvailableStock(item.id(), godownId, null, excludeId))
                    .orElseGet(() -> MoneyUtils.scaleInternal(item.currentQty()));
        });
    }
}

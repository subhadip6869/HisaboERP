package app.vercel.originsd.hisaboerp.features.accounts.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentreRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Application service for Cost Centre master CRUD and strict 100% BigDecimal allocation validation.
 */
public final class CostCentreService {

    private final CostCentreRepository repository;
    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public CostCentreService(
            CostCentreRepository repository,
            TransactionManager transactionManager,
            AuditLogService auditLogService
    ) {
        this.repository = Objects.requireNonNull(repository);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public List<CostCentre> listActiveCostCentres() {
        return repository.findAllActive();
    }

    public CostCentre createCostCentre(String name, Long parentId, String category) {
        CostCentre cc = new CostCentre(0L, name, parentId, category, true);
        return transactionManager.executeInTransaction(conn -> {
            CostCentre saved = repository.insert(conn, cc);
            auditLogService.record(conn, "COST_CENTRE", saved.id(), AuditAction.CREATE,
                    null, "{\"name\":\"" + saved.name() + "\"}", "Created Cost Centre " + saved.name());
            return saved;
        });
    }

    public CostCentre updateCostCentre(long id, String name, Long parentId, String category) {
        if (parentId != null && parentId == id) {
            throw new AccountingValidationException("A Cost Centre cannot be its own parent.");
        }
        CostCentre cc = new CostCentre(id, name, parentId, category, true);
        return transactionManager.executeInTransaction(conn -> {
            CostCentre updated = repository.update(conn, cc);
            auditLogService.record(conn, "COST_CENTRE", updated.id(), AuditAction.UPDATE,
                    null, "{\"name\":\"" + updated.name() + "\"}", "Updated Cost Centre " + updated.name());
            return updated;
        });
    }

    public void deleteCostCentre(long id) {
        int usages = repository.countUsages(id);
        if (usages > 0) {
            throw new AccountingValidationException(
                    "Cannot delete Cost Centre: referenced in " + usages + " posted voucher line(s).");
        }
        transactionManager.executeVoidInTransaction(conn -> {
            repository.softDelete(conn, id);
            auditLogService.record(conn, "COST_CENTRE", id, AuditAction.DELETE,
                    null, null, "Deleted Cost Centre #" + id);
        });
    }

    /**
     * Validates that the sum of Cost Centre allocations equals {@code expectedLineAmount}
     * to exact BigDecimal precision.
     */
    public static void validateAllocations(BigDecimal expectedLineAmount, List<CostCentreAllocation> allocations) {
        BigDecimal expected = MoneyUtils.scaleInternal(expectedLineAmount);
        if (allocations == null || allocations.isEmpty()) {
            throw new AccountingValidationException("At least one Cost Centre allocation is required.");
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (CostCentreAllocation a : allocations) {
            if (!MoneyUtils.isPositive(a.amount())) {
                throw new AccountingValidationException("Cost Centre allocation amount must be positive.");
            }
            sum = sum.add(MoneyUtils.scaleInternal(a.amount()));
        }
        if (MoneyUtils.scaleInternal(sum).compareTo(expected) != 0) {
            throw new AccountingValidationException(
                    "Cost Centre allocations total (" + MoneyUtils.scaleDisplay(sum)
                            + ") must equal ledger line amount (" + MoneyUtils.scaleDisplay(expected) + ").");
        }
    }
}

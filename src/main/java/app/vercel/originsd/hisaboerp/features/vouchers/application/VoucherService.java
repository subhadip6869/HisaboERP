package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerCommandRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherCommandRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategyRegistry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.CashBankRuleStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.ContraVoucherStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.InvoiceVoucherStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.JournalVoucherStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StockJournalStrategy;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Orchestrates ACID voucher posting, ledger & stock balance updates, bill & bank allocations,
 * cancellation (Alt+X), alteration, and duplication (Alt+2).
 */
public final class VoucherService {

    private final VoucherQueryRepository queryRepository;
    private final VoucherCommandRepository commandRepository;
    private final LedgerQueryRepository ledgerQueryRepository;
    private final LedgerCommandRepository ledgerCommandRepository;
    private final StockItemRepository stockItemRepository;
    private final VoucherPostingStrategyRegistry strategyRegistry;
    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public VoucherService(
            VoucherQueryRepository queryRepository,
            VoucherCommandRepository commandRepository,
            LedgerQueryRepository ledgerQueryRepository,
            LedgerCommandRepository ledgerCommandRepository,
            StockItemRepository stockItemRepository,
            VoucherPostingStrategyRegistry strategyRegistry,
            TransactionManager transactionManager,
            AuditLogService auditLogService
    ) {
        this.queryRepository = Objects.requireNonNull(queryRepository);
        this.commandRepository = Objects.requireNonNull(commandRepository);
        this.ledgerQueryRepository = Objects.requireNonNull(ledgerQueryRepository);
        this.ledgerCommandRepository = Objects.requireNonNull(ledgerCommandRepository);
        this.stockItemRepository = Objects.requireNonNull(stockItemRepository);
        this.strategyRegistry = Objects.requireNonNull(strategyRegistry);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public Voucher postVoucher(Voucher draft) {
        Objects.requireNonNull(draft, "draft voucher must not be null");
        Voucher prepared = enrichInventoryMovementsIfNeeded(draft);
        strategyRegistry.getStrategy(prepared.voucherTypeCode()).validate(prepared);

        BigDecimal totalAmount = computeTotalAmount(prepared);
        long voucherTypeId = prepared.voucherTypeId() > 0
                ? prepared.voucherTypeId()
                : queryRepository.resolveVoucherTypeId(prepared.voucherTypeCode());

        return transactionManager.executeInTransaction(conn -> {
            String voucherNumber = (prepared.voucherNumber() == null || prepared.voucherNumber().isBlank())
                    ? commandRepository.allocateNextVoucherNumber(conn, voucherTypeId)
                    : prepared.voucherNumber().trim();

            List<BillAllocation> resolvedBills = resolveDefaultBillAllocations(prepared, voucherNumber, totalAmount);

            Voucher toInsert = new Voucher(
                    0L,
                    voucherNumber,
                    voucherTypeId,
                    prepared.voucherTypeCode(),
                    prepared.voucherDate(),
                    prepared.effectiveDate(),
                    prepared.referenceNo(),
                    prepared.referenceDate(),
                    prepared.partyLedgerId(),
                    prepared.partyLedgerName(),
                    prepared.narration(),
                    totalAmount,
                    VoucherStatus.POSTED,
                    prepared.optional(),
                    prepared.placeOfSupplyStateCode(),
                    prepared.entries(),
                    prepared.inventoryEntries(),
                    prepared.entryMode(),
                    prepared.originalInvoiceNo(),
                    prepared.originalInvoiceDate(),
                    prepared.noteReason(),
                    prepared.statutoryAdjustmentReason(),
                    prepared.dispatchDetails(),
                    prepared.itemLines(),
                    resolvedBills,
                    prepared.bankAllocations(),
                    prepared.costCentreAllocations(),
                    prepared.tdsEntries()
            );

            Voucher saved = commandRepository.insert(conn, toInsert);

            if (!saved.optional()) {
                recomputeLedgerBalances(conn, collectLedgerIds(saved.entries()));
                recomputeStockBalances(conn, collectStockItemIds(saved.inventoryEntries()));
            }

            auditLogService.record(
                    conn,
                    "VOUCHER",
                    saved.id(),
                    AuditAction.CREATE,
                    null,
                    "{\"voucherNo\":\"" + saved.voucherNumber() + "\",\"type\":\"" + saved.voucherTypeCode()
                            + "\",\"amount\":\"" + MoneyUtils.toDbString(saved.totalAmount()) + "\"}",
                    "Posted " + saved.voucherTypeCode().getDisplayName() + " #" + saved.voucherNumber()
            );

            return saved;
        });
    }

    /**
     * Cancels a posted voucher (Alt+X): preserves voucher number with CANCELLED status
     * and reverses all accounting and inventory balance effects atomically.
     */
    public Voucher cancelVoucher(long voucherId) {
        Voucher existing = queryRepository.findById(voucherId)
                .orElseThrow(() -> new AccountingValidationException("Voucher not found: " + voucherId));
        if (existing.status() == VoucherStatus.CANCELLED) {
            throw new AccountingValidationException("Voucher #" + existing.voucherNumber() + " is already cancelled.");
        }

        return transactionManager.executeInTransaction(conn -> {
            commandRepository.markCancelled(conn, voucherId);
            if (!existing.optional()) {
                recomputeLedgerBalances(conn, collectLedgerIds(existing.entries()));
                recomputeStockBalances(conn, collectStockItemIds(existing.inventoryEntries()));
            }
            auditLogService.record(
                    conn,
                    "VOUCHER",
                    voucherId,
                    AuditAction.CANCEL,
                    "{\"status\":\"POSTED\",\"amount\":\"" + MoneyUtils.toDbString(existing.totalAmount()) + "\"}",
                    "{\"status\":\"CANCELLED\"}",
                    "Cancelled " + existing.voucherTypeCode().getDisplayName() + " #" + existing.voucherNumber()
            );
            return queryRepository.findById(voucherId).orElseThrow();
        });
    }

    /**
     * Duplicates an existing voucher onto a target date with a newly allocated voucher number (Alt+2).
     */
    public Voucher duplicateVoucher(long sourceVoucherId, LocalDate newDate) {
        Voucher source = queryRepository.findById(sourceVoucherId)
                .orElseThrow(() -> new AccountingValidationException("Source voucher not found: " + sourceVoucherId));
        LocalDate effectiveDate = newDate != null ? newDate : LocalDate.now();
        Voucher clone = new Voucher(
                0L,
                null,
                source.voucherTypeId(),
                source.voucherTypeCode(),
                effectiveDate,
                effectiveDate,
                source.referenceNo(),
                source.referenceDate(),
                source.partyLedgerId(),
                source.partyLedgerName(),
                source.narration(),
                source.totalAmount(),
                VoucherStatus.POSTED,
                source.optional(),
                source.placeOfSupplyStateCode(),
                source.entries(),
                source.inventoryEntries(),
                source.entryMode(),
                source.originalInvoiceNo(),
                source.originalInvoiceDate(),
                source.noteReason(),
                source.statutoryAdjustmentReason(),
                source.dispatchDetails(),
                source.itemLines(),
                List.of(),
                source.bankAllocations()
        );
        return postVoucher(clone);
    }

    /**
     * Alters an existing voucher atomically (including restoring a CANCELLED voucher back to POSTED):
     * reverses old balances only if previously POSTED, validates new lines, updates the voucher,
     * applies new balances, and records UPDATE or RESTORE in audit_logs.
     */
    public Voucher updateVoucher(long voucherId, Voucher updatedDraft) {
        Objects.requireNonNull(updatedDraft, "updatedDraft must not be null");
        Voucher existing = queryRepository.findById(voucherId)
                .orElseThrow(() -> new AccountingValidationException("Voucher not found: " + voucherId));
        boolean wasCancelled = existing.status() == VoucherStatus.CANCELLED;

        Voucher enrichedDraft = enrichInventoryMovementsIfNeeded(updatedDraft);
        Voucher toValidate = new Voucher(
                existing.id(),
                existing.voucherNumber(),
                existing.voucherTypeId(),
                existing.voucherTypeCode(),
                enrichedDraft.voucherDate(),
                enrichedDraft.effectiveDate(),
                enrichedDraft.referenceNo(),
                enrichedDraft.referenceDate(),
                enrichedDraft.partyLedgerId(),
                enrichedDraft.partyLedgerName(),
                enrichedDraft.narration(),
                MoneyUtils.ZERO,
                VoucherStatus.POSTED,
                enrichedDraft.optional(),
                enrichedDraft.placeOfSupplyStateCode(),
                enrichedDraft.entries(),
                enrichedDraft.inventoryEntries(),
                enrichedDraft.entryMode(),
                enrichedDraft.originalInvoiceNo(),
                enrichedDraft.originalInvoiceDate(),
                enrichedDraft.noteReason(),
                enrichedDraft.statutoryAdjustmentReason(),
                enrichedDraft.dispatchDetails(),
                enrichedDraft.itemLines(),
                enrichedDraft.billAllocations(),
                enrichedDraft.bankAllocations(),
                enrichedDraft.costCentreAllocations(),
                enrichedDraft.tdsEntries()
        );
        strategyRegistry.getStrategy(existing.voucherTypeCode()).validate(toValidate);
        BigDecimal newTotalAmount = computeTotalAmount(toValidate);
        List<BillAllocation> resolvedBills = resolveDefaultBillAllocations(toValidate, existing.voucherNumber(), newTotalAmount);

        Voucher finalVoucher = new Voucher(
                existing.id(),
                existing.voucherNumber(),
                existing.voucherTypeId(),
                existing.voucherTypeCode(),
                toValidate.voucherDate(),
                toValidate.effectiveDate(),
                toValidate.referenceNo(),
                toValidate.referenceDate(),
                toValidate.partyLedgerId(),
                toValidate.partyLedgerName(),
                toValidate.narration(),
                newTotalAmount,
                VoucherStatus.POSTED,
                toValidate.optional(),
                toValidate.placeOfSupplyStateCode(),
                toValidate.entries(),
                toValidate.inventoryEntries(),
                toValidate.entryMode(),
                toValidate.originalInvoiceNo(),
                toValidate.originalInvoiceDate(),
                toValidate.noteReason(),
                toValidate.statutoryAdjustmentReason(),
                toValidate.dispatchDetails(),
                toValidate.itemLines(),
                resolvedBills,
                toValidate.bankAllocations(),
                toValidate.costCentreAllocations(),
                toValidate.tdsEntries()
        );

        return transactionManager.executeInTransaction(conn -> {
            Set<Long> affectedLedgers = new LinkedHashSet<>();
            if (!wasCancelled && !existing.optional()) {
                affectedLedgers.addAll(collectLedgerIds(existing.entries()));
            }
            Set<Long> affectedItems = new LinkedHashSet<>();
            if (!wasCancelled && !existing.optional()) {
                affectedItems.addAll(collectStockItemIds(existing.inventoryEntries()));
            }

            commandRepository.update(conn, finalVoucher);

            if (!finalVoucher.optional()) {
                affectedLedgers.addAll(collectLedgerIds(finalVoucher.entries()));
                affectedItems.addAll(collectStockItemIds(finalVoucher.inventoryEntries()));
            }
            recomputeLedgerBalances(conn, affectedLedgers);
            recomputeStockBalances(conn, affectedItems);
            auditLogService.record(
                    conn,
                    "VOUCHER",
                    voucherId,
                    wasCancelled ? AuditAction.RESTORE : AuditAction.UPDATE,
                    "{\"status\":\"" + existing.status().name() + "\",\"amount\":\"" + MoneyUtils.toDbString(existing.totalAmount()) + "\"}",
                    "{\"status\":\"POSTED\",\"amount\":\"" + MoneyUtils.toDbString(finalVoucher.totalAmount()) + "\"}",
                    (wasCancelled ? "Restored & altered " : "Altered ")
                            + existing.voucherTypeCode().getDisplayName() + " #" + existing.voucherNumber()
            );
            return queryRepository.findById(voucherId).orElseThrow();
        });
    }

    public Optional<Voucher> findById(long voucherId) {
        return queryRepository.findById(voucherId);
    }

    public List<Voucher> listRecentVouchers(int limit) {
        return queryRepository.findRecent(limit);
    }

    public List<Voucher> listVouchersByDateRange(LocalDate from, LocalDate to) {
        return queryRepository.findByDateRange(from, to);
    }

    private Voucher enrichInventoryMovementsIfNeeded(Voucher draft) {
        if (!draft.inventoryEntries().isEmpty() || draft.itemLines().isEmpty()) {
            return draft;
        }
        VoucherParentType type = draft.voucherTypeCode();
        if (type != VoucherParentType.SALES && type != VoucherParentType.PURCHASE
                && type != VoucherParentType.CREDIT_NOTE && type != VoucherParentType.DEBIT_NOTE) {
            return draft;
        }
        boolean hasPhysicalItems = draft.itemLines().stream()
                .anyMatch(l -> l.lineKind() == VoucherItemLine.LineKind.ITEM && l.stockItemId() != null);
        if (!hasPhysicalItems) {
            return draft;
        }
        Set<Long> serviceItemIds = new LinkedHashSet<>();
        for (VoucherItemLine line : draft.itemLines()) {
            if (line.stockItemId() != null) {
                stockItemRepository.findItemById(line.stockItemId())
                        .filter(StockItem::isService)
                        .ifPresent(s -> serviceItemIds.add(s.id()));
            }
        }
        List<VoucherInventoryEntry> mapped = InventoryMovementMapper.fromInvoiceItemLines(
                type, draft.itemLines(), serviceItemIds);
        return new Voucher(
                draft.id(), draft.voucherNumber(), draft.voucherTypeId(), draft.voucherTypeCode(),
                draft.voucherDate(), draft.effectiveDate(), draft.referenceNo(), draft.referenceDate(),
                draft.partyLedgerId(), draft.partyLedgerName(), draft.narration(), draft.totalAmount(),
                draft.status(), draft.optional(), draft.placeOfSupplyStateCode(),
                draft.entries(), mapped, draft.entryMode(),
                draft.originalInvoiceNo(), draft.originalInvoiceDate(), draft.noteReason(),
                draft.statutoryAdjustmentReason(), draft.dispatchDetails(),
                draft.itemLines(), draft.billAllocations(), draft.bankAllocations(),
                draft.costCentreAllocations(), draft.tdsEntries()
        );
    }

    private List<BillAllocation> resolveDefaultBillAllocations(
            Voucher voucher,
            String voucherNumber,
            BigDecimal totalAmount
    ) {
        if (!voucher.billAllocations().isEmpty() || voucher.partyLedgerId() == null || !MoneyUtils.isPositive(totalAmount)) {
            return voucher.billAllocations();
        }
        VoucherParentType type = voucher.voucherTypeCode();
        if (type != VoucherParentType.SALES && type != VoucherParentType.PURCHASE
                && type != VoucherParentType.CREDIT_NOTE && type != VoucherParentType.DEBIT_NOTE) {
            return voucher.billAllocations();
        }
        Optional<Ledger> partyOpt = ledgerQueryRepository.findById(voucher.partyLedgerId());
        if (partyOpt.isEmpty() || !partyOpt.get().billWiseEnabled()) {
            return voucher.billAllocations();
        }
        Ledger party = partyOpt.get();
        String billNo = (type == VoucherParentType.PURCHASE && voucher.referenceNo() != null && !voucher.referenceNo().isBlank())
                ? voucher.referenceNo().trim()
                : voucherNumber;
        LocalDate billDate = (type == VoucherParentType.PURCHASE && voucher.referenceDate() != null)
                ? voucher.referenceDate()
                : voucher.voucherDate();

        BillAllocation autoBill = BillAllocationService.buildAutoInvoiceBillAllocation(
                type,
                party.id(),
                party.name(),
                billNo,
                billDate,
                party.creditDays(),
                totalAmount,
                voucher.originalInvoiceNo()
        );
        return List.of(autoBill);
    }

    private BigDecimal computeTotalAmount(Voucher draft) {
        if (!draft.entries().isEmpty()) {
            return draft.entries().stream()
                    .filter(e -> e.entryType() == DrCr.DR)
                    .map(VoucherEntry::amount)
                    .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        }
        if (!draft.inventoryEntries().isEmpty()) {
            BigDecimal outTotal = draft.inventoryEntries().stream()
                    .filter(i -> i.movementType() == VoucherInventoryEntry.MovementType.OUT)
                    .map(VoucherInventoryEntry::amount)
                    .reduce(MoneyUtils.ZERO, MoneyUtils::add);
            if (MoneyUtils.isPositive(outTotal)) {
                return outTotal;
            }
            return draft.inventoryEntries().stream()
                    .map(VoucherInventoryEntry::amount)
                    .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        }
        return MoneyUtils.ZERO;
    }

    private static Set<Long> collectLedgerIds(List<VoucherEntry> entries) {
        Set<Long> ids = new LinkedHashSet<>();
        if (entries != null) {
            for (VoucherEntry entry : entries) {
                if (entry != null && entry.ledgerId() > 0) {
                    ids.add(entry.ledgerId());
                }
            }
        }
        return ids;
    }

    private static Set<Long> collectStockItemIds(List<VoucherInventoryEntry> items) {
        Set<Long> ids = new LinkedHashSet<>();
        if (items != null) {
            for (VoucherInventoryEntry inv : items) {
                if (inv != null && inv.stockItemId() > 0) {
                    ids.add(inv.stockItemId());
                }
            }
        }
        return ids;
    }

    private void recomputeLedgerBalances(Connection conn, Set<Long> ledgerIds) throws SQLException {
        for (Long ledgerId : ledgerIds) {
            ledgerCommandRepository.recomputeCurrentBalance(conn, ledgerId);
        }
    }

    private void recomputeStockBalances(Connection conn, Set<Long> stockItemIds) throws SQLException {
        for (Long stockItemId : stockItemIds) {
            stockItemRepository.recomputeStockBalance(conn, stockItemId);
        }
    }

    public static VoucherPostingStrategyRegistry defaultStrategyRegistry(LedgerQueryRepository ledgerRepo) {
        return defaultStrategyRegistry(ledgerRepo, null);
    }

    public static VoucherPostingStrategyRegistry defaultStrategyRegistry(
            LedgerQueryRepository ledgerRepo,
            VoucherConfigRepository configRepo
    ) {
        return new VoucherPostingStrategyRegistry(List.of(
                new ContraVoucherStrategy(ledgerRepo),
                new CashBankRuleStrategy(VoucherParentType.PAYMENT, DrCr.CR, ledgerRepo),
                new CashBankRuleStrategy(VoucherParentType.RECEIPT, DrCr.DR, ledgerRepo),
                new JournalVoucherStrategy(ledgerRepo, configRepo),
                new InvoiceVoucherStrategy(VoucherParentType.SALES),
                new InvoiceVoucherStrategy(VoucherParentType.PURCHASE),
                new InvoiceVoucherStrategy(VoucherParentType.CREDIT_NOTE),
                new InvoiceVoucherStrategy(VoucherParentType.DEBIT_NOTE),
                new StockJournalStrategy()
        ));
    }
}

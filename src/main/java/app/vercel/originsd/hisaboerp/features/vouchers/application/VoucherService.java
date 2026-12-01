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
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherCommandRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherPostingStrategyRegistry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Orchestrates ACID voucher posting, ledger & stock balance updates, cancellation (Alt+X), and duplication (Alt+2).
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
        strategyRegistry.getStrategy(draft.voucherTypeCode()).validate(draft);

        BigDecimal totalAmount = computeTotalAmount(draft);
        long voucherTypeId = draft.voucherTypeId() > 0
                ? draft.voucherTypeId()
                : queryRepository.resolveVoucherTypeId(draft.voucherTypeCode());

        return transactionManager.executeInTransaction(conn -> {
            String voucherNumber = (draft.voucherNumber() == null || draft.voucherNumber().isBlank())
                    ? commandRepository.allocateNextVoucherNumber(conn, voucherTypeId)
                    : draft.voucherNumber().trim();

            Voucher toInsert = new Voucher(
                    0L,
                    voucherNumber,
                    voucherTypeId,
                    draft.voucherTypeCode(),
                    draft.voucherDate(),
                    draft.effectiveDate(),
                    draft.referenceNo(),
                    draft.referenceDate(),
                    draft.partyLedgerId(),
                    draft.partyLedgerName(),
                    draft.narration(),
                    totalAmount,
                    VoucherStatus.POSTED,
                    draft.optional(),
                    draft.placeOfSupplyStateCode(),
                    draft.entries(),
                    draft.inventoryEntries()
            );

            Voucher saved = commandRepository.insert(conn, toInsert);

            if (!saved.optional()) {
                applyLedgerEffects(conn, saved.entries(), false);
                applyInventoryEffects(conn, saved.inventoryEntries(), false);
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
                applyLedgerEffects(conn, existing.entries(), true);
                applyInventoryEffects(conn, existing.inventoryEntries(), true);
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
                source.inventoryEntries()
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

        Voucher toValidate = new Voucher(
                existing.id(),
                existing.voucherNumber(),
                existing.voucherTypeId(),
                existing.voucherTypeCode(),
                updatedDraft.voucherDate(),
                updatedDraft.effectiveDate(),
                updatedDraft.referenceNo(),
                updatedDraft.referenceDate(),
                updatedDraft.partyLedgerId(),
                updatedDraft.partyLedgerName(),
                updatedDraft.narration(),
                MoneyUtils.ZERO,
                VoucherStatus.POSTED,
                updatedDraft.optional(),
                updatedDraft.placeOfSupplyStateCode(),
                updatedDraft.entries(),
                updatedDraft.inventoryEntries()
        );
        strategyRegistry.getStrategy(existing.voucherTypeCode()).validate(toValidate);
        BigDecimal newTotalAmount = computeTotalAmount(toValidate);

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
                toValidate.inventoryEntries()
        );

        return transactionManager.executeInTransaction(conn -> {
            if (!wasCancelled && !existing.optional()) {
                applyLedgerEffects(conn, existing.entries(), true);
                applyInventoryEffects(conn, existing.inventoryEntries(), true);
            }
            commandRepository.update(conn, finalVoucher);
            if (!finalVoucher.optional()) {
                applyLedgerEffects(conn, finalVoucher.entries(), false);
                applyInventoryEffects(conn, finalVoucher.inventoryEntries(), false);
            }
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

    private BigDecimal computeTotalAmount(Voucher draft) {
        if (!draft.entries().isEmpty()) {
            return draft.entries().stream()
                    .filter(e -> e.entryType() == DrCr.DR)
                    .map(VoucherEntry::amount)
                    .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        }
        return draft.inventoryEntries().stream()
                .map(VoucherInventoryEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
    }

    private void applyLedgerEffects(Connection conn, List<VoucherEntry> entries, boolean reverse) throws SQLException {
        for (VoucherEntry entry : entries) {
            Ledger ledger = ledgerQueryRepository.findById(entry.ledgerId())
                    .orElseThrow(() -> new AccountingValidationException("Ledger not found: " + entry.ledgerId()));

            BigDecimal signedCurrent = ledger.currentBalanceType() == DrCr.DR
                    ? ledger.currentBalance()
                    : ledger.currentBalance().negate();

            DrCr effectiveType = reverse ? entry.entryType().opposite() : entry.entryType();
            BigDecimal delta = effectiveType == DrCr.DR ? entry.amount() : entry.amount().negate();
            BigDecimal updatedSigned = MoneyUtils.add(signedCurrent, delta);

            DrCr newType = updatedSigned.signum() >= 0 ? DrCr.DR : DrCr.CR;
            BigDecimal newAbs = updatedSigned.abs();
            ledgerCommandRepository.updateCurrentBalance(conn, ledger.id(), newAbs, newType);
        }
    }

    private void applyInventoryEffects(Connection conn, List<VoucherInventoryEntry> items, boolean reverse) throws SQLException {
        for (VoucherInventoryEntry inv : items) {
            StockItem item = stockItemRepository.findItemById(inv.stockItemId())
                    .orElseThrow(() -> new AccountingValidationException("Stock Item not found: " + inv.stockItemId()));

            boolean isInward = inv.movementType() == VoucherInventoryEntry.MovementType.IN;
            if (reverse) {
                isInward = !isInward;
            }

            BigDecimal newQty = isInward
                    ? MoneyUtils.add(item.currentQty(), inv.quantity())
                    : MoneyUtils.subtract(item.currentQty(), inv.quantity());
            BigDecimal newValue = isInward
                    ? MoneyUtils.add(item.currentValue(), inv.amount())
                    : MoneyUtils.subtract(item.currentValue(), inv.amount());

            stockItemRepository.updateStockBalance(conn, item.id(), newQty, newValue);
        }
    }

    public static VoucherPostingStrategyRegistry defaultStrategyRegistry(LedgerQueryRepository ledgerRepo) {
        return new VoucherPostingStrategyRegistry(List.of(
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.ContraVoucherStrategy(ledgerRepo),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.CashBankRuleStrategy(
                        VoucherParentType.PAYMENT, DrCr.CR, ledgerRepo),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.CashBankRuleStrategy(
                        VoucherParentType.RECEIPT, DrCr.DR, ledgerRepo),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StandardDoubleEntryStrategy(VoucherParentType.JOURNAL),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StandardDoubleEntryStrategy(VoucherParentType.SALES),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StandardDoubleEntryStrategy(VoucherParentType.PURCHASE),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StandardDoubleEntryStrategy(VoucherParentType.CREDIT_NOTE),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StandardDoubleEntryStrategy(VoucherParentType.DEBIT_NOTE),
                new app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.StockJournalStrategy()
        ));
    }
}

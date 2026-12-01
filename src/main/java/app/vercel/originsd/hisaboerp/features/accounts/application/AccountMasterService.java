package app.vercel.originsd.hisaboerp.features.accounts.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountNature;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerCommandRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Application use-case service for Account Groups and Ledgers.
 */
public final class AccountMasterService {

    private final AccountGroupRepository groupRepository;
    private final LedgerQueryRepository ledgerQueryRepository;
    private final LedgerCommandRepository ledgerCommandRepository;
    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public AccountMasterService(
            AccountGroupRepository groupRepository,
            LedgerQueryRepository ledgerQueryRepository,
            LedgerCommandRepository ledgerCommandRepository,
            TransactionManager transactionManager,
            AuditLogService auditLogService
    ) {
        this.groupRepository = Objects.requireNonNull(groupRepository);
        this.ledgerQueryRepository = Objects.requireNonNull(ledgerQueryRepository);
        this.ledgerCommandRepository = Objects.requireNonNull(ledgerCommandRepository);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public List<AccountGroup> listAllGroups() {
        return groupRepository.findAll();
    }

    public AccountGroup createSubGroup(String name, long parentGroupId) {
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Account Group name must not be blank.");
        }
        if (groupRepository.findByName(name.trim()).isPresent()) {
            throw new AccountingValidationException("Account Group already exists: " + name.trim());
        }
        AccountGroup parent = groupRepository.findById(parentGroupId)
                .orElseThrow(() -> new AccountingValidationException("Parent Account Group not found."));
        AccountNature nature = parent.nature();
        return groupRepository.create(name.trim(), parent.id(), nature, parent.affectsGrossProfit());
    }

    public List<Ledger> listActiveLedgers() {
        return ledgerQueryRepository.findAllActive();
    }

    public List<Ledger> searchLedgers(String query) {
        return ledgerQueryRepository.searchByName(query);
    }

    public Ledger createLedger(
            String name,
            long groupId,
            BigDecimal openingBalance,
            DrCr openingType,
            String gstin,
            String stateCode
    ) {
        if (name == null || name.isBlank()) {
            throw new AccountingValidationException("Ledger name must not be blank.");
        }
        String trimmedName = name.trim();
        if (ledgerQueryRepository.findByName(trimmedName).isPresent()) {
            throw new AccountingValidationException("A Ledger named '" + trimmedName + "' already exists.");
        }
        AccountGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new AccountingValidationException("Invalid Account Group selected."));

        BigDecimal scaledOpening = MoneyUtils.scaleInternal(openingBalance);
        if (MoneyUtils.isNegative(scaledOpening)) {
            throw new AccountingValidationException("Opening balance cannot be negative; use Dr/Cr indicator.");
        }
        DrCr effectiveType = openingType != null ? openingType : group.nature().getNormalBalance();

        return transactionManager.executeInTransaction(conn -> {
            Ledger toCreate = new Ledger(
                    0L, trimmedName, null, group.id(), group.name(),
                    scaledOpening, effectiveType, scaledOpening, effectiveType,
                    gstin, stateCode, null, GstRegistrationType.REGULAR,
                    MoneyUtils.ZERO, 0, null, null, null, false, true
            );
            Ledger created = ledgerCommandRepository.create(toCreate);
            auditLogService.record(
                    conn,
                    "LEDGER",
                    created.id(),
                    AuditAction.CREATE,
                    null,
                    "{\"name\":\"" + created.name() + "\",\"group\":\"" + group.name() + "\"}",
                    "Created ledger " + created.name()
            );
            return created;
        });
    }

    public Ledger updateLedger(long ledgerId, String newName, long groupId, String gstin, String stateCode) {
        Ledger existing = ledgerQueryRepository.findById(ledgerId)
                .orElseThrow(() -> new AccountingValidationException("Ledger not found."));
        if (newName == null || newName.isBlank()) {
            throw new AccountingValidationException("Ledger name must not be blank.");
        }
        String trimmed = newName.trim();
        ledgerQueryRepository.findByName(trimmed).ifPresent(dup -> {
            if (dup.id() != ledgerId) {
                throw new AccountingValidationException("Another ledger named '" + trimmed + "' already exists.");
            }
        });
        AccountGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new AccountingValidationException("Invalid Account Group selected."));

        return transactionManager.executeInTransaction(conn -> {
            Ledger updated = new Ledger(
                    existing.id(), trimmed, existing.alias(), group.id(), group.name(),
                    existing.openingBalance(), existing.openingBalanceType(),
                    existing.currentBalance(), existing.currentBalanceType(),
                    gstin, stateCode, existing.pan(), existing.registrationType(),
                    existing.creditLimit(), existing.creditDays(),
                    existing.bankAccountNo(), existing.ifscCode(), existing.bankName(),
                    existing.systemDefault(), existing.active()
            );
            ledgerCommandRepository.update(updated);
            auditLogService.record(
                    conn, "LEDGER", ledgerId, AuditAction.UPDATE,
                    "{\"name\":\"" + existing.name() + "\"}",
                    "{\"name\":\"" + updated.name() + "\"}",
                    "Updated ledger " + updated.name()
            );
            return ledgerQueryRepository.findById(ledgerId).orElse(updated);
        });
    }

    public void deleteLedger(long ledgerId) {
        Ledger existing = ledgerQueryRepository.findById(ledgerId)
                .orElseThrow(() -> new AccountingValidationException("Ledger not found."));
        if (existing.systemDefault()) {
            throw new AccountingValidationException("System default ledger '" + existing.name() + "' cannot be deleted.");
        }
        transactionManager.executeVoidInTransaction(conn -> {
            ledgerCommandRepository.softDelete(ledgerId);
            auditLogService.record(
                    conn,
                    "LEDGER",
                    ledgerId,
                    AuditAction.DELETE,
                    "{\"name\":\"" + existing.name() + "\"}",
                    null,
                    "Soft-deleted ledger " + existing.name()
            );
        });
    }
}

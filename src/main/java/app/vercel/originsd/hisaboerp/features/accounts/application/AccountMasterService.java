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
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository.LedgerVoucherStats;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.BalanceResult;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.OpeningBalanceSummary;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Application use-case service for Account Groups, Ledgers, Opening Balance Reconciliation,
 * and Ledger Protection Guards.
 */
public final class AccountMasterService {

    public record LedgerSaveRequest(
            String name,
            String alias,
            long groupId,
            BigDecimal openingBalance,
            DrCr openingType,
            GstRegistrationType registrationType,
            String gstin,
            String pan,
            String stateCode,
            String stateName,
            String address,
            String phone,
            String email,
            boolean billWiseEnabled,
            int creditDays,
            BigDecimal creditLimit,
            String bankAccountHolder,
            String bankAccountNo,
            String ifscCode,
            String bankName,
            String bankBranch,
            String taxType,
            String taxHead,
            BigDecimal taxRate,
            boolean gstApplicable,
            String hsnSac,
            boolean costCentresEnabled,
            boolean tdsDeductible,
            String tdsDeducteeType,
            Long defaultTdsSectionId
    ) {
        public LedgerSaveRequest(
                String name, String alias, long groupId, BigDecimal openingBalance, DrCr openingType,
                GstRegistrationType registrationType, String gstin, String pan, String stateCode,
                String stateName, String address, String phone, String email, boolean billWiseEnabled,
                int creditDays, BigDecimal creditLimit, String bankAccountHolder, String bankAccountNo,
                String ifscCode, String bankName, String bankBranch, String taxType, String taxHead,
                BigDecimal taxRate, boolean gstApplicable, String hsnSac, boolean costCentresEnabled
        ) {
            this(name, alias, groupId, openingBalance, openingType, registrationType, gstin, pan,
                    stateCode, stateName, address, phone, email, billWiseEnabled, creditDays, creditLimit,
                    bankAccountHolder, bankAccountNo, ifscCode, bankName, bankBranch, taxType, taxHead,
                    taxRate, gstApplicable, hsnSac, costCentresEnabled, false, "Company", null);
        }
    }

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
        String trimmed = name.trim();
        if (groupRepository.findByName(trimmed).isPresent()) {
            throw new AccountingValidationException("Account Group already exists: " + trimmed);
        }
        AccountGroup parent = groupRepository.findById(parentGroupId)
                .orElseThrow(() -> new AccountingValidationException("Parent Account Group not found."));
        AccountNature nature = parent.nature();
        return transactionManager.executeInTransaction(conn -> {
            AccountGroup created = groupRepository.create(trimmed, parent.id(), nature, parent.affectsGrossProfit());
            auditLogService.record(
                    conn, "ACCOUNT_GROUP", created.id(), AuditAction.CREATE,
                    null,
                    "{\"name\":\"" + created.name() + "\",\"parent\":\"" + parent.name() + "\",\"nature\":\"" + nature.name() + "\"}",
                    "Created account sub-group " + created.name()
            );
            return created;
        });
    }

    public AccountGroup updateSubGroup(long groupId, String newName, long parentGroupId) {
        AccountGroup existing = groupRepository.findById(groupId)
                .orElseThrow(() -> new AccountingValidationException("Account Group not found."));
        if (existing.systemDefault()) {
            throw new AccountingValidationException(
                    "System-seeded Account Group '" + existing.name() + "' cannot be modified.");
        }
        if (newName == null || newName.isBlank()) {
            throw new AccountingValidationException("Account Group name must not be blank.");
        }
        String trimmed = newName.trim();
        groupRepository.findByName(trimmed).ifPresent(dup -> {
            if (dup.id() != groupId) {
                throw new AccountingValidationException("Another Account Group named '" + trimmed + "' already exists.");
            }
        });
        if (parentGroupId == groupId) {
            throw new AccountingValidationException("An Account Group cannot be its own parent.");
        }
        AccountGroup parent = groupRepository.findById(parentGroupId)
                .orElseThrow(() -> new AccountingValidationException("Parent Account Group not found."));
        if (wouldCreateGroupCycle(groupId, parentGroupId)) {
            throw new AccountingValidationException("Invalid parent group: cannot assign a descendant as parent.");
        }

        return transactionManager.executeInTransaction(conn -> {
            groupRepository.update(groupId, trimmed, parent.id(), parent.nature(), parent.affectsGrossProfit());
            auditLogService.record(
                    conn, "ACCOUNT_GROUP", groupId, AuditAction.UPDATE,
                    "{\"name\":\"" + existing.name() + "\",\"nature\":\"" + existing.nature().name() + "\"}",
                    "{\"name\":\"" + trimmed + "\",\"nature\":\"" + parent.nature().name() + "\"}",
                    "Updated account sub-group " + trimmed
            );
            return groupRepository.findById(groupId).orElseThrow();
        });
    }

    public void deleteSubGroup(long groupId) {
        AccountGroup existing = groupRepository.findById(groupId)
                .orElseThrow(() -> new AccountingValidationException("Account Group not found."));
        if (existing.systemDefault()) {
            throw new AccountingValidationException(
                    "System-seeded Account Group '" + existing.name() + "' cannot be deleted.");
        }
        int childGroups = groupRepository.countChildGroups(groupId);
        if (childGroups > 0) {
            throw new AccountingValidationException(
                    "Cannot delete group '" + existing.name() + "': contains " + childGroups + " child sub-group(s).");
        }
        int childLedgers = groupRepository.countActiveLedgers(groupId);
        if (childLedgers > 0) {
            throw new AccountingValidationException(
                    "Cannot delete group '" + existing.name() + "': contains " + childLedgers + " ledger(s).");
        }
        transactionManager.executeVoidInTransaction(conn -> {
            groupRepository.delete(groupId);
            auditLogService.record(
                    conn, "ACCOUNT_GROUP", groupId, AuditAction.DELETE,
                    "{\"name\":\"" + existing.name() + "\"}",
                    null,
                    "Deleted account sub-group " + existing.name()
            );
        });
    }

    private boolean wouldCreateGroupCycle(long targetGroupId, long candidateParentId) {
        Map<Long, AccountGroup> byId = new HashMap<>();
        for (AccountGroup g : groupRepository.findAll()) {
            byId.put(g.id(), g);
        }
        Set<Long> visited = new HashSet<>();
        Long cursor = candidateParentId;
        while (cursor != null && visited.add(cursor)) {
            if (cursor == targetGroupId) {
                return true;
            }
            AccountGroup node = byId.get(cursor);
            cursor = node != null ? node.parentId() : null;
        }
        return false;
    }

    public List<Ledger> listActiveLedgers() {
        return ledgerQueryRepository.findAllActive();
    }

    public List<Ledger> searchLedgers(String query) {
        return ledgerQueryRepository.searchByName(query);
    }

    public List<Ledger> filterLedgers(String query, Long groupIdFilter) {
        List<Ledger> matched = (query == null || query.isBlank())
                ? listActiveLedgers()
                : searchLedgers(query);
        if (groupIdFilter == null) {
            return matched;
        }
        Set<Long> treeGroupIds = collectSubtreeGroupIds(groupIdFilter);
        return matched.stream()
                .filter(l -> treeGroupIds.contains(l.groupId()))
                .toList();
    }

    public Set<Long> collectSubtreeGroupIds(long rootGroupId) {
        List<AccountGroup> all = groupRepository.findAll();
        Set<Long> result = new HashSet<>();
        result.add(rootGroupId);
        boolean added = true;
        while (added) {
            added = false;
            for (AccountGroup g : all) {
                if (g.parentId() != null && result.contains(g.parentId()) && result.add(g.id())) {
                    added = true;
                }
            }
        }
        return result;
    }

    public OpeningBalanceSummary computeOpeningBalanceSummary() {
        return OpeningBalanceReconciler.reconcileLedgers(listActiveLedgers());
    }

    public LedgerVoucherStats getPostedVoucherStats(long ledgerId) {
        return ledgerQueryRepository.getPostedVoucherStats(ledgerId);
    }

    public Ledger createLedger(
            String name,
            long groupId,
            BigDecimal openingBalance,
            DrCr openingType,
            String gstin,
            String stateCode
    ) {
        AccountGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new AccountingValidationException("Invalid Account Group selected."));
        return createLedger(new LedgerSaveRequest(
                name, null, groupId, openingBalance, openingType,
                GstRegistrationType.REGULAR, gstin, null, stateCode, null,
                null, null, null,
                Ledger.isDefaultBillWiseGroup(group.name()), 0, MoneyUtils.ZERO,
                null, null, null, null, null,
                null, null, MoneyUtils.ZERO, false, null, false
        ));
    }

    public Ledger createLedger(LedgerSaveRequest req) {
        Objects.requireNonNull(req, "request must not be null");
        if (req.name() == null || req.name().isBlank()) {
            throw new AccountingValidationException("Ledger name must not be blank.");
        }
        String trimmedName = req.name().trim();
        if (ledgerQueryRepository.findByName(trimmedName).isPresent()) {
            throw new AccountingValidationException("A Ledger named '" + trimmedName + "' already exists.");
        }
        AccountGroup group = groupRepository.findById(req.groupId())
                .orElseThrow(() -> new AccountingValidationException("Invalid Account Group selected."));

        BigDecimal scaledOpening = MoneyUtils.scaleInternal(req.openingBalance());
        if (MoneyUtils.isNegative(scaledOpening)) {
            throw new AccountingValidationException("Opening balance cannot be negative; use Dr/Cr indicator.");
        }
        DrCr effectiveType = req.openingType() != null ? req.openingType() : group.nature().getNormalBalance();
        NormalizedGstinMetadata gstMeta = normalizeAndValidateGstin(
                req.gstin(), req.stateCode(), req.stateName(), req.pan());

        return transactionManager.executeInTransaction(conn -> {
            Ledger toCreate = new Ledger(
                    0L,
                    trimmedName,
                    trimOrNull(req.alias()),
                    group.id(),
                    group.name(),
                    scaledOpening,
                    effectiveType,
                    scaledOpening,
                    effectiveType,
                    gstMeta.gstin(),
                    gstMeta.stateCode(),
                    gstMeta.pan(),
                    req.registrationType() != null ? req.registrationType() : GstRegistrationType.REGULAR,
                    MoneyUtils.scaleInternal(req.creditLimit()),
                    Math.max(0, req.creditDays()),
                    trimOrNull(req.bankAccountNo()),
                    normalizeUpperOrNull(req.ifscCode()),
                    trimOrNull(req.bankName()),
                    false,
                    true,
                    req.billWiseEnabled(),
                    req.costCentresEnabled(),
                    gstMeta.stateName(),
                    trimOrNull(req.address()),
                    trimOrNull(req.phone()),
                    trimOrNull(req.email()),
                    trimOrNull(req.bankAccountHolder()),
                    trimOrNull(req.bankBranch()),
                    trimOrNull(req.taxType()),
                    trimOrNull(req.taxHead()),
                    MoneyUtils.scaleInternal(req.taxRate()),
                    req.gstApplicable(),
                    trimOrNull(req.hsnSac()),
                    req.tdsDeductible(),
                    trimOrNull(req.tdsDeducteeType()),
                    req.defaultTdsSectionId()
            );
            Ledger created = ledgerCommandRepository.create(toCreate);
            auditLogService.record(
                    conn,
                    "LEDGER",
                    created.id(),
                    AuditAction.CREATE,
                    null,
                    "{\"name\":\"" + created.name() + "\",\"group\":\"" + group.name()
                            + "\",\"openingBalance\":\"" + MoneyUtils.toDbString(created.openingBalance())
                            + " " + created.openingBalanceType().name() + "\"}",
                    "Created ledger " + created.name()
            );
            return created;
        });
    }

    public Ledger updateLedger(long ledgerId, String newName, long groupId, String gstin, String stateCode) {
        Ledger existing = ledgerQueryRepository.findById(ledgerId)
                .orElseThrow(() -> new AccountingValidationException("Ledger not found."));
        return updateLedger(ledgerId, new LedgerSaveRequest(
                newName,
                existing.alias(),
                groupId,
                existing.openingBalance(),
                existing.openingBalanceType(),
                existing.registrationType(),
                gstin,
                existing.pan(),
                stateCode,
                existing.stateName(),
                existing.address(),
                existing.phone(),
                existing.email(),
                existing.billWiseEnabled(),
                existing.creditDays(),
                existing.creditLimit(),
                existing.bankAccountHolder(),
                existing.bankAccountNo(),
                existing.ifscCode(),
                existing.bankName(),
                existing.bankBranch(),
                existing.taxType(),
                existing.taxHead(),
                existing.taxRate(),
                existing.gstApplicable(),
                existing.hsnSac(),
                existing.costCentresEnabled()
        ));
    }

    public Ledger updateLedger(long ledgerId, LedgerSaveRequest req) {
        Objects.requireNonNull(req, "request must not be null");
        Ledger existing = ledgerQueryRepository.findById(ledgerId)
                .orElseThrow(() -> new AccountingValidationException("Ledger not found."));
        if (req.name() == null || req.name().isBlank()) {
            throw new AccountingValidationException("Ledger name must not be blank.");
        }
        String trimmed = req.name().trim();

        if (existing.systemDefault() && "Profit & Loss A/c".equalsIgnoreCase(existing.name())) {
            if (!existing.name().equalsIgnoreCase(trimmed) || existing.groupId() != req.groupId()) {
                throw new AccountingValidationException(
                        "System ledger 'Profit & Loss A/c' name and group are locked; only Opening Balance can be updated.");
            }
        }

        ledgerQueryRepository.findByName(trimmed).ifPresent(dup -> {
            if (dup.id() != ledgerId) {
                throw new AccountingValidationException("Another ledger named '" + trimmed + "' already exists.");
            }
        });
        AccountGroup group = groupRepository.findById(req.groupId())
                .orElseThrow(() -> new AccountingValidationException("Invalid Account Group selected."));

        BigDecimal scaledOpening = MoneyUtils.scaleInternal(req.openingBalance());
        if (MoneyUtils.isNegative(scaledOpening)) {
            throw new AccountingValidationException("Opening balance cannot be negative; use Dr/Cr indicator.");
        }
        DrCr effectiveOpeningType = req.openingType() != null ? req.openingType() : existing.openingBalanceType();
        NormalizedGstinMetadata gstMeta = normalizeAndValidateGstin(
                req.gstin(), req.stateCode(), req.stateName(), req.pan());

        return transactionManager.executeInTransaction(conn -> {
            LedgerVoucherStats stats = ledgerQueryRepository.getPostedVoucherStats(ledgerId);
            BalanceResult recalculated = OpeningBalanceReconciler.recalculateCurrentBalance(
                    scaledOpening,
                    effectiveOpeningType,
                    stats.totalPostedDebits(),
                    stats.totalPostedCredits()
            );

            Ledger updated = new Ledger(
                    existing.id(),
                    trimmed,
                    trimOrNull(req.alias()),
                    group.id(),
                    group.name(),
                    scaledOpening,
                    effectiveOpeningType,
                    recalculated.balance(),
                    recalculated.side(),
                    gstMeta.gstin(),
                    gstMeta.stateCode(),
                    gstMeta.pan(),
                    req.registrationType() != null ? req.registrationType() : GstRegistrationType.REGULAR,
                    MoneyUtils.scaleInternal(req.creditLimit()),
                    Math.max(0, req.creditDays()),
                    trimOrNull(req.bankAccountNo()),
                    normalizeUpperOrNull(req.ifscCode()),
                    trimOrNull(req.bankName()),
                    existing.systemDefault(),
                    existing.active(),
                    req.billWiseEnabled(),
                    req.costCentresEnabled(),
                    gstMeta.stateName(),
                    trimOrNull(req.address()),
                    trimOrNull(req.phone()),
                    trimOrNull(req.email()),
                    trimOrNull(req.bankAccountHolder()),
                    trimOrNull(req.bankBranch()),
                    trimOrNull(req.taxType()),
                    trimOrNull(req.taxHead()),
                    MoneyUtils.scaleInternal(req.taxRate()),
                    req.gstApplicable(),
                    trimOrNull(req.hsnSac()),
                    req.tdsDeductible(),
                    trimOrNull(req.tdsDeducteeType()),
                    req.defaultTdsSectionId()
            );
            ledgerCommandRepository.update(updated);

            String oldJson = "{\"name\":\"" + existing.name()
                    + "\",\"openingBalance\":\"" + MoneyUtils.toDbString(existing.openingBalance())
                    + " " + existing.openingBalanceType().name()
                    + "\",\"currentBalance\":\"" + MoneyUtils.toDbString(existing.currentBalance())
                    + " " + existing.currentBalanceType().name() + "\"}";
            String newJson = "{\"name\":\"" + updated.name()
                    + "\",\"openingBalance\":\"" + MoneyUtils.toDbString(updated.openingBalance())
                    + " " + updated.openingBalanceType().name()
                    + "\",\"currentBalance\":\"" + MoneyUtils.toDbString(updated.currentBalance())
                    + " " + updated.currentBalanceType().name() + "\"}";
            auditLogService.record(
                    conn,
                    "LEDGER",
                    ledgerId,
                    AuditAction.UPDATE,
                    oldJson,
                    newJson,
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
        LedgerVoucherStats stats = ledgerQueryRepository.getPostedVoucherStats(ledgerId);
        if (stats.postedVoucherCount() > 0) {
            String unit = stats.postedVoucherCount() == 1 ? "voucher" : "vouchers";
            throw new AccountingValidationException(
                    "Cannot delete ledger: used in " + stats.postedVoucherCount() + " " + unit);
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

    private record NormalizedGstinMetadata(String gstin, String stateCode, String stateName, String pan) {
    }

    private NormalizedGstinMetadata normalizeAndValidateGstin(
            String rawGstin,
            String rawStateCode,
            String rawStateName,
            String rawPan
    ) {
        String gstin = normalizeUpperOrNull(rawGstin);
        String stateCode = trimOrNull(rawStateCode);
        String stateName = trimOrNull(rawStateName);
        String pan = normalizeUpperOrNull(rawPan);

        if (gstin != null) {
            if (!GstinValidator.isValid(gstin)) {
                throw new AccountingValidationException("Invalid 15-character GSTIN format: " + gstin);
            }
            if (stateCode == null) {
                stateCode = GstinValidator.extractStateCode(gstin).orElse(null);
            }
            if (pan == null) {
                pan = GstinValidator.extractPan(gstin).orElse(null);
            }
        }
        if (stateCode != null && stateName == null) {
            stateName = GstinValidator.resolveStateName(stateCode).orElse(null);
        }
        return new NormalizedGstinMetadata(gstin, stateCode, stateName, pan);
    }

    private static String trimOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeUpperOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase();
    }
}

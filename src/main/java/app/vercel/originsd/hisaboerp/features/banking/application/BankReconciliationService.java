package app.vercel.originsd.hisaboerp.features.banking.application;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogService;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Bank Reconciliation (BRS) & Cheque Register service for Cash and Bank ledgers.
 */
public final class BankReconciliationService {

    public record BrsEntry(
            long entryId,
            long voucherId,
            LocalDate voucherDate,
            String voucherNumber,
            VoucherParentType voucherType,
            String ledgerName,
            DrCr side,
            BigDecimal amount,
            String instrumentNo,
            LocalDate bankReconcileDate
    ) {
    }

    private final TransactionManager transactionManager;
    private final AuditLogService auditLogService;

    public BankReconciliationService(TransactionManager transactionManager, AuditLogService auditLogService) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.auditLogService = Objects.requireNonNull(auditLogService);
    }

    public List<BrsEntry> listBankEntries(Long bankLedgerId) {
        String sql = """
                SELECT ve.id AS entry_id, v.id AS voucher_id, v.voucher_date, v.voucher_number,
                       v.voucher_type_code, l.name AS ledger_name, ve.entry_type, ve.amount,
                       ve.instrument_no, ve.bank_reconcile_date
                FROM voucher_entries ve
                JOIN vouchers v ON v.id = ve.voucher_id
                JOIN ledgers l ON l.id = ve.ledger_id
                JOIN account_groups g ON g.id = l.group_id
                WHERE v.status = 'POSTED'
                  AND g.name IN ('Bank Accounts', 'Bank OD A/c')
                """ + (bankLedgerId != null ? " AND l.id = ? " : "") + """
                ORDER BY v.voucher_date DESC, v.id DESC
                """;

        return transactionManager.executeReadOnly(conn -> {
            List<BrsEntry> list = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                if (bankLedgerId != null) {
                    ps.setLong(1, bankLedgerId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String recDate = rs.getString("bank_reconcile_date");
                        list.add(new BrsEntry(
                                rs.getLong("entry_id"),
                                rs.getLong("voucher_id"),
                                LocalDate.parse(rs.getString("voucher_date")),
                                rs.getString("voucher_number"),
                                VoucherParentType.valueOf(rs.getString("voucher_type_code")),
                                rs.getString("ledger_name"),
                                DrCr.valueOf(rs.getString("entry_type")),
                                MoneyUtils.of(rs.getString("amount")),
                                rs.getString("instrument_no"),
                                recDate == null || recDate.isBlank() ? null : LocalDate.parse(recDate)
                        ));
                    }
                }
            }
            return list;
        });
    }

    public void reconcileEntry(long entryId, LocalDate bankDate) {
        String sql = "UPDATE voucher_entries SET bank_reconcile_date = ? WHERE id = ?";
        transactionManager.executeVoidInTransaction(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                if (bankDate != null) {
                    ps.setString(1, bankDate.toString());
                } else {
                    ps.setNull(1, java.sql.Types.VARCHAR);
                }
                ps.setLong(2, entryId);
                ps.executeUpdate();
            }
            auditLogService.record(
                    conn, "BRS_ENTRY", entryId, AuditAction.UPDATE,
                    null, "{\"bankReconcileDate\":\"" + bankDate + "\"}",
                    "Updated bank reconciliation date"
            );
        });
    }
}

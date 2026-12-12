package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.reports.domain.DrillDownTarget;
import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generates Bills Receivable (DR) and Bills Payable (CR) Ageing reports (0-30, 31-60, 61-90, &gt;90 days)
 * strictly from posted {@code bill_allocations}.
 */
public final class BillsAgeingReportGenerator implements FinancialReportGenerator {

    private final ReportType reportType;
    private final TransactionManager transactionManager;

    public BillsAgeingReportGenerator(ReportType reportType, TransactionManager transactionManager) {
        if (reportType != ReportType.BILLS_RECEIVABLE_AGEING && reportType != ReportType.BILLS_PAYABLE_AGEING) {
            throw new IllegalArgumentException("Unsupported ageing report type: " + reportType);
        }
        this.reportType = reportType;
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return reportType;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        DrCr targetSide = reportType == ReportType.BILLS_RECEIVABLE_AGEING ? DrCr.DR : DrCr.CR;
        LocalDate asOf = filter.toDate();

        String newRefSql = """
                SELECT ba.id, ba.ledger_id, l.name AS ledger_name, ba.bill_name,
                       ba.bill_date, ba.amount
                FROM bill_allocations ba
                JOIN vouchers v ON v.id = ba.voucher_id
                JOIN ledgers l ON l.id = ba.ledger_id
                WHERE v.status = 'POSTED'
                  AND v.voucher_date <= ?
                  AND ba.ref_type = 'NEW_REF'
                  AND ba.dr_cr = ?
                ORDER BY ba.bill_date, l.name
                """;
        String settledSql = """
                SELECT ba.settled_against_bill_id, SUM(CAST(ba.amount AS REAL)) AS settled_sum
                FROM bill_allocations ba
                JOIN vouchers v ON v.id = ba.voucher_id
                WHERE v.status = 'POSTED'
                  AND v.voucher_date <= ?
                  AND ba.ref_type = 'AGAINST_REF'
                  AND ba.settled_against_bill_id IS NOT NULL
                GROUP BY ba.settled_against_bill_id
                """;

        return transactionManager.executeReadOnly(conn -> {
            Map<Long, BigDecimal> settledByBill = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(settledSql)) {
                ps.setString(1, asOf.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        settledByBill.put(rs.getLong("settled_against_bill_id"),
                                MoneyUtils.of(BigDecimal.valueOf(rs.getDouble("settled_sum"))));
                    }
                }
            }

            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalPending = MoneyUtils.ZERO;
            BigDecimal b0_30 = MoneyUtils.ZERO;
            BigDecimal b31_60 = MoneyUtils.ZERO;
            BigDecimal b61_90 = MoneyUtils.ZERO;
            BigDecimal b90Plus = MoneyUtils.ZERO;

            try (PreparedStatement ps = conn.prepareStatement(newRefSql)) {
                ps.setString(1, asOf.toString());
                ps.setString(2, targetSide.name());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long billId = rs.getLong("id");
                        long ledgerId = rs.getLong("ledger_id");
                        String partyName = rs.getString("ledger_name");
                        String billName = rs.getString("bill_name");
                        String billDateRaw = rs.getString("bill_date");
                        LocalDate billDate = billDateRaw == null ? asOf : LocalDate.parse(billDateRaw);
                        BigDecimal orig = MoneyUtils.of(rs.getString("amount"));
                        BigDecimal settled = settledByBill.getOrDefault(billId, MoneyUtils.ZERO);
                        BigDecimal pending = MoneyUtils.subtract(orig, settled);
                        if (!MoneyUtils.isPositive(pending)) {
                            continue;
                        }

                        long days = Math.max(0, ChronoUnit.DAYS.between(billDate, asOf));
                        String bucket;
                        if (days <= 30) {
                            bucket = "0-30 days";
                            b0_30 = MoneyUtils.add(b0_30, pending);
                        } else if (days <= 60) {
                            bucket = "31-60 days";
                            b31_60 = MoneyUtils.add(b31_60, pending);
                        } else if (days <= 90) {
                            bucket = "61-90 days";
                            b61_90 = MoneyUtils.add(b61_90, pending);
                        } else {
                            bucket = ">90 days";
                            b90Plus = MoneyUtils.add(b90Plus, pending);
                        }

                        totalPending = MoneyUtils.add(totalPending, pending);
                        BigDecimal dr = targetSide == DrCr.DR ? pending : MoneyUtils.ZERO;
                        BigDecimal cr = targetSide == DrCr.CR ? pending : MoneyUtils.ZERO;
                        rows.add(new ReportRow(
                                partyName + " — " + billName,
                                billDate + " (" + days + "d • " + bucket + ")",
                                dr,
                                cr,
                                ledgerId,
                                DrillDownTarget.LEDGER_STATEMENT
                        ));
                    }
                }
            }

            String summaryNote = reportType.getTitle() + ": ₹ " + IndianCurrencyFormatter.format(totalPending)
                    + "  |  0-30d: ₹ " + IndianCurrencyFormatter.format(b0_30)
                    + "  |  31-60d: ₹ " + IndianCurrencyFormatter.format(b31_60)
                    + "  |  61-90d: ₹ " + IndianCurrencyFormatter.format(b61_90)
                    + "  |  >90d: ₹ " + IndianCurrencyFormatter.format(b90Plus);

            return new ReportResult(
                    reportType,
                    reportType.getTitle(),
                    "As at " + asOf,
                    rows,
                    targetSide == DrCr.DR ? totalPending : MoneyUtils.ZERO,
                    targetSide == DrCr.CR ? totalPending : MoneyUtils.ZERO,
                    summaryNote
            );
        });
    }
}

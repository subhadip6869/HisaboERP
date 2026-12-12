package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generates GSTR-1 HSN/SAC Summary grouped by HSN/SAC code and official GST UQC
 * across all POSTED Sales Invoices minus Credit Notes.
 */
public final class Gstr1HsnSummaryReportGenerator implements FinancialReportGenerator {

    private static final class HsnAccumulator {
        final String hsn;
        final String uqc;
        BigDecimal qty = MoneyUtils.ZERO;
        BigDecimal taxable = MoneyUtils.ZERO;
        BigDecimal igst = MoneyUtils.ZERO;
        BigDecimal cgst = MoneyUtils.ZERO;
        BigDecimal sgst = MoneyUtils.ZERO;
        BigDecimal cess = MoneyUtils.ZERO;
        BigDecimal totalValue = MoneyUtils.ZERO;

        HsnAccumulator(String hsn, String uqc) {
            this.hsn = hsn;
            this.uqc = uqc;
        }
    }

    private final TransactionManager transactionManager;

    public Gstr1HsnSummaryReportGenerator(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.GSTR1_HSN_SUMMARY;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String sql = """
                SELECT v.voucher_type_code,
                       COALESCE(NULLIF(TRIM(vil.hsn_sac_code), ''), NULLIF(TRIM(si.hsn_sac_code), ''), 'UNSPECIFIED') AS hsn,
                       COALESCE(NULLIF(TRIM(bu.uqc_code), ''), NULLIF(TRIM(iu.uqc_code), ''), 'OTH') AS uqc,
                       vil.billed_qty,
                       vil.quantity,
                       vil.taxable_amount,
                       vil.igst_amount,
                       vil.cgst_amount,
                       vil.sgst_amount,
                       vil.cess_amount,
                       vil.total_amount
                FROM voucher_item_lines vil
                JOIN vouchers v ON v.id = vil.voucher_id
                LEFT JOIN stock_items si ON si.id = vil.stock_item_id
                LEFT JOIN units_of_measure bu ON bu.id = vil.billed_unit_id
                LEFT JOIN units_of_measure iu ON iu.id = si.unit_id
                WHERE v.status = 'POSTED'
                  AND v.is_optional = 0
                  AND v.voucher_type_code IN ('SALES', 'CREDIT_NOTE')
                  AND vil.line_kind IN ('ITEM', 'SERVICE')
                  AND v.voucher_date >= ? AND v.voucher_date <= ?
                ORDER BY hsn, uqc
                """;

        return transactionManager.executeReadOnly(conn -> {
            Map<String, HsnAccumulator> grouped = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, filter.fromDate().toString());
                ps.setString(2, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String type = rs.getString("voucher_type_code");
                        BigDecimal sign = "CREDIT_NOTE".equals(type) ? BigDecimal.ONE.negate() : BigDecimal.ONE;
                        String hsn = rs.getString("hsn");
                        String uqc = rs.getString("uqc");
                        String key = hsn + "::" + uqc;

                        HsnAccumulator acc = grouped.computeIfAbsent(key, k -> new HsnAccumulator(hsn, uqc));
                        BigDecimal billedQty = MoneyUtils.of(rs.getString("billed_qty"));
                        BigDecimal lineQty = MoneyUtils.isPositive(billedQty) ? billedQty : MoneyUtils.of(rs.getString("quantity"));

                        acc.qty = MoneyUtils.add(acc.qty, MoneyUtils.multiply(lineQty, sign));
                        acc.taxable = MoneyUtils.add(acc.taxable, MoneyUtils.multiply(MoneyUtils.of(rs.getString("taxable_amount")), sign));
                        acc.igst = MoneyUtils.add(acc.igst, MoneyUtils.multiply(MoneyUtils.of(rs.getString("igst_amount")), sign));
                        acc.cgst = MoneyUtils.add(acc.cgst, MoneyUtils.multiply(MoneyUtils.of(rs.getString("cgst_amount")), sign));
                        acc.sgst = MoneyUtils.add(acc.sgst, MoneyUtils.multiply(MoneyUtils.of(rs.getString("sgst_amount")), sign));
                        acc.cess = MoneyUtils.add(acc.cess, MoneyUtils.multiply(MoneyUtils.of(rs.getString("cess_amount")), sign));
                        acc.totalValue = MoneyUtils.add(acc.totalValue, MoneyUtils.multiply(MoneyUtils.of(rs.getString("total_amount")), sign));
                    }
                }
            }

            List<ReportRow> rows = new ArrayList<>();
            BigDecimal grandTaxable = MoneyUtils.ZERO;
            BigDecimal grandTotalValue = MoneyUtils.ZERO;

            for (HsnAccumulator acc : grouped.values()) {
                grandTaxable = MoneyUtils.add(grandTaxable, acc.taxable);
                grandTotalValue = MoneyUtils.add(grandTotalValue, acc.totalValue);

                String details = "UQC: " + acc.uqc
                        + " | Qty: " + MoneyUtils.scaleDisplay(acc.qty)
                        + " | IGST: ₹ " + IndianCurrencyFormatter.format(acc.igst)
                        + " | CGST: ₹ " + IndianCurrencyFormatter.format(acc.cgst)
                        + " | SGST: ₹ " + IndianCurrencyFormatter.format(acc.sgst)
                        + (MoneyUtils.isPositive(acc.cess) ? " | Cess: ₹ " + IndianCurrencyFormatter.format(acc.cess) : "");

                rows.add(new ReportRow(
                        acc.hsn + " (" + acc.uqc + ")",
                        details,
                        acc.taxable,
                        acc.totalValue,
                        null,
                        null
                ));
            }

            return new ReportResult(
                    ReportType.GSTR1_HSN_SUMMARY,
                    "GSTR-1 HSN/SAC Summary",
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    grandTaxable,
                    grandTotalValue,
                    "HSN Groups: " + rows.size()
                            + "  |  Total Taxable: ₹ " + IndianCurrencyFormatter.format(grandTaxable)
                            + "  |  Total Invoice Value: ₹ " + IndianCurrencyFormatter.format(grandTotalValue)
            );
        });
    }
}

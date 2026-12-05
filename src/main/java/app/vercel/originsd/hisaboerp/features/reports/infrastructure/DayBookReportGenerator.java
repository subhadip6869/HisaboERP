package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.reports.domain.DrillDownTarget;
import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Generates Day Book listing all vouchers in the selected date range.
 */
public final class DayBookReportGenerator implements FinancialReportGenerator {

    private final VoucherQueryRepository voucherRepo;

    public DayBookReportGenerator(VoucherQueryRepository voucherRepo) {
        this.voucherRepo = Objects.requireNonNull(voucherRepo);
    }

    @Override
    public ReportType getType() {
        return ReportType.DAY_BOOK;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<Voucher> vouchers = voucherRepo.findByDateRange(filter.fromDate(), filter.toDate());
        List<ReportRow> rows = new ArrayList<>();
        BigDecimal total = MoneyUtils.ZERO;

        for (Voucher v : vouchers) {
            String particulars = v.voucherDate() + "  #" + v.voucherNumber()
                    + (v.narration() != null && !v.narration().isBlank() ? " - " + v.narration() : "");
            BigDecimal amt = v.status() == VoucherStatus.CANCELLED ? MoneyUtils.ZERO : v.totalAmount();
            total = MoneyUtils.add(total, amt);
            rows.add(new ReportRow(
                    particulars,
                    v.voucherTypeCode().getDisplayName() + " (" + v.status().name() + ")",
                    amt,
                    MoneyUtils.ZERO,
                    v.id(),
                    DrillDownTarget.VOUCHER
            ));
        }

        return new ReportResult(
                ReportType.DAY_BOOK,
                "Day Book",
                filter.fromDate() + " to " + filter.toDate(),
                rows,
                total,
                MoneyUtils.ZERO,
                rows.size() + " voucher(s)"
        );
    }
}

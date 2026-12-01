package app.vercel.originsd.hisaboerp.features.io.application;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Exports any ReportResult to an Excel (.xlsx) workbook using FastExcel (Alt+E).
 */
public final class ExcelReportExporter {

    private ExcelReportExporter() {
    }

    public static void export(ReportResult report, String companyName, Path targetXlsx) {
        Objects.requireNonNull(report, "report must not be null");
        Objects.requireNonNull(targetXlsx, "targetXlsx must not be null");

        try {
            if (targetXlsx.getParent() != null) {
                Files.createDirectories(targetXlsx.getParent());
            }
            try (OutputStream out = Files.newOutputStream(targetXlsx);
                 Workbook wb = new Workbook(out, "HisaboERP", "1.0")) {
                Worksheet ws = wb.newWorksheet("Report");
                ws.value(0, 0, companyName != null ? companyName : "HisaboERP");
                ws.value(1, 0, report.title() + " (" + report.periodLabel() + ")");

                int headerRow = 3;
                ws.value(headerRow, 0, "Particulars");
                ws.value(headerRow, 1, "Group / Type");
                ws.value(headerRow, 2, "Debit (INR)");
                ws.value(headerRow, 3, "Credit (INR)");

                int rowIdx = headerRow + 1;
                for (ReportRow row : report.rows()) {
                    ws.value(rowIdx, 0, row.particulars());
                    ws.value(rowIdx, 1, row.category());
                    ws.value(rowIdx, 2, MoneyUtils.scaleDisplay(row.debitAmount()).doubleValue());
                    ws.value(rowIdx, 3, MoneyUtils.scaleDisplay(row.creditAmount()).doubleValue());
                    rowIdx++;
                }

                ws.value(rowIdx, 0, "TOTAL");
                ws.value(rowIdx, 2, MoneyUtils.scaleDisplay(report.totalDebit()).doubleValue());
                ws.value(rowIdx, 3, MoneyUtils.scaleDisplay(report.totalCredit()).doubleValue());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to export Excel report to " + targetXlsx, e);
        }
    }
}

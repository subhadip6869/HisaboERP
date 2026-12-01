package app.vercel.originsd.hisaboerp.features.io;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.io.application.ExcelReportExporter;
import app.vercel.originsd.hisaboerp.features.io.application.PdfReportExporter;
import app.vercel.originsd.hisaboerp.features.io.application.XmlDataExchangeService;
import app.vercel.originsd.hisaboerp.features.io.application.XmlDataExchangeService.ImportSummary;
import app.vercel.originsd.hisaboerp.features.reports.application.ReportService;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BalanceSheetReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.DayBookReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.GstSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.LedgerStatementReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ProfitAndLossReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.TrialBalanceReportGenerator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class XmlAndReportExportTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesReportsExportsPdfExcelAndRoundTripsXml() throws Exception {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );

        ActiveCompanySession sourceSession = companyService.createCompany(
                "Source Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(sourceSession.getTransactionManager());
        AccountMasterService acctService = new AccountMasterService(
                new SqliteAccountGroupRepository(sourceSession.getTransactionManager()),
                ledgerRepo, ledgerRepo,
                sourceSession.getTransactionManager(),
                sourceSession.getAuditLogService()
        );

        AccountGroup salesGroup = acctService.listAllGroups().stream()
                .filter(g -> g.name().equals("Sales Accounts")).findFirst().orElseThrow();
        Ledger salesLedger = acctService.createLedger("Local Sales", salesGroup.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();

        SqliteVoucherRepository vchRepo = new SqliteVoucherRepository(sourceSession.getTransactionManager());
        VoucherService vchService = new VoucherService(
                vchRepo, vchRepo, ledgerRepo, ledgerRepo,
                new SqliteStockItemRepository(sourceSession.getTransactionManager()),
                VoucherService.defaultStrategyRegistry(ledgerRepo),
                sourceSession.getTransactionManager(),
                sourceSession.getAuditLogService()
        );
        vchService.postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                "INV-1", null, null, null, "Cash Sale",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("25000"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesLedger.id(), salesLedger.name(), DrCr.CR, new BigDecimal("25000"), null, null, null, null)
                ),
                List.of()
        ));

        // 1. Reports + PDF + Excel
        var tm = sourceSession.getTransactionManager();
        ProfitAndLossReportGenerator pnl = new ProfitAndLossReportGenerator(tm);
        ReportService reportService = new ReportService(List.of(
                new TrialBalanceReportGenerator(ledgerRepo),
                pnl,
                new BalanceSheetReportGenerator(tm, pnl),
                new DayBookReportGenerator(vchRepo),
                new LedgerStatementReportGenerator(ledgerRepo, tm),
                new GstSummaryReportGenerator(ReportType.GSTR_1, tm),
                new GstSummaryReportGenerator(ReportType.GSTR_3B, tm)
        ));
        ReportResult tb = reportService.generate(ReportType.TRIAL_BALANCE,
                new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(tb.totalDebit()).isEqualByComparingTo("25000.0000");
        assertThat(tb.totalCredit()).isEqualByComparingTo("25000.0000");

        ReportResult pnlResult = reportService.generate(ReportType.PROFIT_AND_LOSS,
                new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(pnlResult.summaryNote()).contains("Net Profit");
        assertThat(pnlResult.totalDebit()).isEqualByComparingTo("25000.0000");
        assertThat(pnlResult.totalCredit()).isEqualByComparingTo("25000.0000");

        ReportResult bsResult = reportService.generate(ReportType.BALANCE_SHEET,
                new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(bsResult.totalDebit()).isEqualByComparingTo("25000.0000");
        assertThat(bsResult.totalCredit()).isEqualByComparingTo("25000.0000");

        Path pdf = tempDir.resolve("exports").resolve("tb.pdf");
        Path xlsx = tempDir.resolve("exports").resolve("tb.xlsx");
        PdfReportExporter.export(tb, "Source Co", pdf);
        ExcelReportExporter.export(tb, "Source Co", xlsx);
        assertThat(Files.size(pdf)).isGreaterThan(500);
        assertThat(Files.size(xlsx)).isGreaterThan(500);

        // 2. XML Export
        Path masterXml = tempDir.resolve("exports").resolve("Master.xml");
        Path dayBookXml = tempDir.resolve("exports").resolve("DayBook.xml");
        XmlDataExchangeService.exportMastersXml(acctService.listAllGroups(), acctService.listActiveLedgers(), masterXml);
        XmlDataExchangeService.exportDayBookXml(vchService.listRecentVouchers(50), dayBookXml);
        companyService.shutActiveCompany();

        // 3. XML Round-Trip Import into fresh company
        ActiveCompanySession targetSession = companyService.createCompany(
                "Target Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        SqliteLedgerRepository targetLedgerRepo = new SqliteLedgerRepository(targetSession.getTransactionManager());
        AccountMasterService targetAcct = new AccountMasterService(
                new SqliteAccountGroupRepository(targetSession.getTransactionManager()),
                targetLedgerRepo, targetLedgerRepo,
                targetSession.getTransactionManager(),
                targetSession.getAuditLogService()
        );
        SqliteVoucherRepository targetVchRepo = new SqliteVoucherRepository(targetSession.getTransactionManager());
        VoucherService targetVch = new VoucherService(
                targetVchRepo, targetVchRepo, targetLedgerRepo, targetLedgerRepo,
                new SqliteStockItemRepository(targetSession.getTransactionManager()),
                VoucherService.defaultStrategyRegistry(targetLedgerRepo),
                targetSession.getTransactionManager(),
                targetSession.getAuditLogService()
        );

        ImportSummary masterSummary = XmlDataExchangeService.importMastersXml(masterXml, targetAcct);
        assertThat(masterSummary.importedCount()).isGreaterThanOrEqualTo(1);

        ImportSummary vchSummary = XmlDataExchangeService.importDayBookXml(dayBookXml, targetAcct, targetVch);
        assertThat(vchSummary.importedCount()).isEqualTo(1);
        assertThat(targetLedgerRepo.findByName("Local Sales").orElseThrow().currentBalance())
                .isEqualByComparingTo("25000.0000");

        companyService.shutActiveCompany();
    }
}

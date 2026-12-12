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
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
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

    @Test
    void importsTallyUtf16MasterXmlWithCustomSubGroupsAndSpecialChars() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("tally-test"));
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Tally Import Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo, ledgerRepo,
                session.getTransactionManager(),
                session.getAuditLogService()
        );

        String tallyXml = """
                <ENVELOPE>
                 <HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER>
                 <BODY>
                  <IMPORTDATA>
                   <REQUESTDATA>
                    <TALLYMESSAGE xmlns:UDF="TallyUDF">
                     <GROUP NAME="Capital Increase" RESERVEDNAME="">
                      <PARENT>Capital Account</PARENT>
                      <LANGUAGENAME.LIST><NAME.LIST TYPE="String"><NAME>Capital Increase</NAME></NAME.LIST></LANGUAGENAME.LIST>
                     </GROUP>
                    </TALLYMESSAGE>
                    <TALLYMESSAGE xmlns:UDF="TallyUDF">
                     <LEDGER NAME="Bank Ch.&#4;" RESERVEDNAME="">
                      <PARENT>Capital Increase</PARENT>
                      <OPENINGBALANCE>-450.59</OPENINGBALANCE>
                      <LANGUAGENAME.LIST><NAME.LIST TYPE="String"><NAME>Bank Ch.</NAME></NAME.LIST></LANGUAGENAME.LIST>
                     </LEDGER>
                    </TALLYMESSAGE>
                    <TALLYMESSAGE xmlns:UDF="TallyUDF">
                     <LEDGER NAME="Profit &amp; Loss A/c" RESERVEDNAME="Profit &amp; Loss A/c">
                      <PARENT/>
                     </LEDGER>
                    </TALLYMESSAGE>
                    <TALLYMESSAGE xmlns:UDF="TallyUDF">
                     <LEDGER NAME="T.V LG 24&quot;" RESERVEDNAME="">
                      <PARENT>Fixed Assets</PARENT>
                      <OPENINGBALANCE>-6042.00</OPENINGBALANCE>
                     </LEDGER>
                    </TALLYMESSAGE>
                   </REQUESTDATA>
                  </IMPORTDATA>
                 </BODY>
                </ENVELOPE>
                """;

        Path utf16Xml = tempDir.resolve("TallyMasterUtf16.xml");
        byte[] bom = new byte[]{(byte) 0xFF, (byte) 0xFE};
        byte[] content = tallyXml.getBytes(java.nio.charset.StandardCharsets.UTF_16LE);
        byte[] combined = new byte[bom.length + content.length];
        System.arraycopy(bom, 0, combined, 0, bom.length);
        System.arraycopy(content, 0, combined, bom.length, content.length);
        Files.write(utf16Xml, combined);

        ImportSummary summary = XmlDataExchangeService.importMastersXml(utf16Xml, acct);
        assertThat(summary.importedCount()).isEqualTo(3); // 1 custom group + 2 new ledgers
        assertThat(acct.listAllGroups().stream().anyMatch(g -> g.name().equals("Capital Increase"))).isTrue();
        Ledger bankCh = ledgerRepo.findByName("Bank Ch.").orElseThrow();
        assertThat(bankCh.groupName()).isEqualTo("Capital Increase");
        assertThat(bankCh.openingBalance()).isEqualByComparingTo("450.5900");
        assertThat(bankCh.openingBalanceType()).isEqualTo(DrCr.DR);
        assertThat(ledgerRepo.findByName("T.V LG 24\"").orElseThrow().groupName()).isEqualTo("Fixed Assets");

        companyService.shutActiveCompany();
    }

    @Test
    void autoImportsCombinedTallyPrimeMastersInventoryAndItemInvoiceVouchers() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("tallyprime-auto"));
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "TallyPrime Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo, ledgerRepo,
                session.getTransactionManager(),
                session.getAuditLogService()
        );
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(session.getTransactionManager());
        InventoryMasterService inv = new InventoryMasterService(
                stockRepo, session.getTransactionManager(), session.getAuditLogService());
        SqliteVoucherRepository vchRepo = new SqliteVoucherRepository(session.getTransactionManager());
        VoucherService vch = new VoucherService(
                vchRepo, vchRepo, ledgerRepo, ledgerRepo, stockRepo,
                VoucherService.defaultStrategyRegistry(ledgerRepo),
                session.getTransactionManager(), session.getAuditLogService()
        );

        String combinedXml = """
                <ENVELOPE>
                 <BODY><IMPORTDATA><REQUESTDATA>
                  <TALLYMESSAGE>
                   <LEDGER NAME="Acme Buyer">
                    <PARENT>Sundry Debtors</PARENT>
                    <LEDGSTREGDETAILS.LIST>
                     <STATE>Maharashtra</STATE>
                     <GSTIN>27ABCDE1234F1Z5</GSTIN>
                    </LEDGSTREGDETAILS.LIST>
                   </LEDGER>
                  </TALLYMESSAGE>
                  <TALLYMESSAGE>
                   <LEDGER NAME="GST Sales">
                    <PARENT>Sales Accounts</PARENT>
                   </LEDGER>
                  </TALLYMESSAGE>
                  <TALLYMESSAGE>
                   <UNIT NAME="Box">
                    <ORIGINALNAME>Boxes</ORIGINALNAME>
                    <GSTREPUOM>BOX-BOXES</GSTREPUOM>
                    <DECIMALPLACES>0</DECIMALPLACES>
                   </UNIT>
                  </TALLYMESSAGE>
                  <TALLYMESSAGE>
                   <STOCKITEM NAME="HD Receiver">
                    <PARENT>Primary</PARENT>
                    <BASEUNITS>Box</BASEUNITS>
                    <HSNDETAILS.LIST><HSNCODE>8528</HSNCODE></HSNDETAILS.LIST>
                    <GSTDETAILS.LIST>
                     <TAXABILITY>Taxable</TAXABILITY>
                     <RATEDETAILS.LIST><GSTRATE>18</GSTRATE></RATEDETAILS.LIST>
                    </GSTDETAILS.LIST>
                    <OPENINGBALANCE>10 Box</OPENINGBALANCE>
                    <OPENINGRATE>1000.00/Box</OPENINGRATE>
                   </STOCKITEM>
                  </TALLYMESSAGE>
                  <TALLYMESSAGE>
                   <VOUCHER VCHTYPE="Sales">
                    <DATE>20260415</DATE>
                    <VOUCHERTYPENAME>Sales</VOUCHERTYPENAME>
                    <VOUCHERNUMBER>TP-101</VOUCHERNUMBER>
                    <PARTYLEDGERNAME>Acme Buyer</PARTYLEDGERNAME>
                    <LEDGERENTRIES.LIST>
                     <LEDGERNAME>Acme Buyer</LEDGERNAME>
                     <ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>
                     <AMOUNT>-2000.00</AMOUNT>
                    </LEDGERENTRIES.LIST>
                    <ALLINVENTORYENTRIES.LIST>
                     <STOCKITEMNAME>HD Receiver</STOCKITEMNAME>
                     <BILLEDQTY>2 Box</BILLEDQTY>
                     <RATE>1000.00/Box</RATE>
                     <AMOUNT>2000.00</AMOUNT>
                     <ACCOUNTINGALLOCATIONS.LIST>
                      <LEDGERNAME>GST Sales</LEDGERNAME>
                      <ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE>
                      <AMOUNT>2000.00</AMOUNT>
                     </ACCOUNTINGALLOCATIONS.LIST>
                    </ALLINVENTORYENTRIES.LIST>
                   </VOUCHER>
                  </TALLYMESSAGE>
                  <TALLYMESSAGE>
                   <VOUCHER VCHTYPE="Sales">
                    <DATE>20260416</DATE>
                    <VOUCHERNUMBER>TP-CANCEL</VOUCHERNUMBER>
                    <ISCANCELLED>Yes</ISCANCELLED>
                   </VOUCHER>
                  </TALLYMESSAGE>
                 </REQUESTDATA></IMPORTDATA></BODY>
                </ENVELOPE>
                """;

        Path combinedPath = tempDir.resolve("CombinedTallyPrime.xml");
        Files.writeString(combinedPath, combinedXml, java.nio.charset.StandardCharsets.UTF_8);

        ImportSummary summary = XmlDataExchangeService.importAutoXml(combinedPath, acct, inv, vch);
        assertThat(summary.importedCount()).isEqualTo(4); // 2 ledgers + 1 stock item + 1 posted voucher (Box unit pre-seeded)
        assertThat(summary.skippedCount()).isEqualTo(1);  // cancelled voucher

        Ledger buyer = ledgerRepo.findByName("Acme Buyer").orElseThrow();
        assertThat(buyer.gstin()).isEqualTo("27ABCDE1234F1Z5");
        assertThat(buyer.stateCode()).isEqualTo("27");
        assertThat(buyer.currentBalance()).isEqualByComparingTo("2000.0000");

        var hdReceiver = stockRepo.findItemByName("HD Receiver").orElseThrow();
        assertThat(hdReceiver.hsnSacCode()).isEqualTo("8528");
        assertThat(hdReceiver.gstRate()).isEqualByComparingTo("18.0000");
        assertThat(hdReceiver.currentQty()).isEqualByComparingTo("8.0000"); // 10 opening - 2 sold

        companyService.shutActiveCompany();
    }
}

package app.vercel.originsd.hisaboerp.features.vouchers;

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
import app.vercel.originsd.hisaboerp.features.vouchers.application.BillAllocationService;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankTransactionType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.VoucherPdfExporter;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.CashBankVoucherController;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.DoubleEntryVoucherController;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherShellController;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherTemplateFactory;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherStep2TemplateAndPdfTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initToolkit() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
            latch.await(5, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            // JavaFX Platform already initialized
        }
    }

    @Test
    void loadsStep2FxmlTemplatesViaVoucherTemplateFactoryAndExportsVoucherPdf() throws Exception {
        assertThat(VoucherShellController.class.getResource(
                "/app/vercel/originsd/hisaboerp/features/vouchers/VoucherShell.fxml")).isNotNull();

        VoucherTemplateFactory factory = new VoucherTemplateFactory();
        var cashBankLoaded = factory.load(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY);
        assertThat(cashBankLoaded.root()).isNotNull();
        assertThat(cashBankLoaded.controller()).isInstanceOf(CashBankVoucherController.class);
        assertThat(cashBankLoaded.controller().getMode()).isEqualTo(VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY);

        var doubleEntryLoaded = factory.load(VoucherTemplateMode.DOUBLE_ENTRY);
        assertThat(doubleEntryLoaded.root()).isNotNull();
        assertThat(doubleEntryLoaded.controller()).isInstanceOf(DoubleEntryVoucherController.class);
        assertThat(doubleEntryLoaded.controller().getMode()).isEqualTo(VoucherTemplateMode.DOUBLE_ENTRY);

        // Post a Contra & Journal with Cost Centre + Bank Allocation + Statutory Reason + Export PDF
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Step2 Test Co", "West Bengal", "19", "19ABCDE1234F1Z5", LocalDate.of(2026, 4, 1)
        );
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(tm),
                ledgerRepo, ledgerRepo, tm, session.getAuditLogService()
        );

        AccountGroup bankGrp = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Bank Accounts")).findFirst().orElseThrow();
        AccountGroup expGrp = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Indirect Expenses")).findFirst().orElseThrow();

        Ledger hdfc = acct.createLedger("HDFC Bank", bankGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger auditFee = acct.createLedger("Audit Fees", expGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger provisions = acct.createLedger("Audit Provision", expGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();

        SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(tm);
        CostCentre cc = voucherRepo.getOrCreateCostCentre("Kolkata HQ");
        assertThat(voucherRepo.findAllCostCentres()).extracting(CostCentre::name).contains("Kolkata HQ");

        SqliteVoucherConfigRepository configRepo = new SqliteVoucherConfigRepository(tm);
        VoucherService voucherService = new VoucherService(
                voucherRepo, voucherRepo, ledgerRepo, ledgerRepo,
                new SqliteStockItemRepository(tm),
                VoucherService.defaultStrategyRegistry(ledgerRepo, configRepo),
                tm, session.getAuditLogService()
        );
        VoucherPostingOrchestrator orchestrator = new VoucherPostingOrchestrator(
                voucherService, new BillAllocationService(voucherRepo)
        );

        BankAllocation bankAlloc = new BankAllocation(
                0L, 0L, null, hdfc.id(), hdfc.name(),
                BankTransactionType.CASH_DEPOSIT, "SLIP-101", LocalDate.of(2026, 4, 12),
                null, "HDFC", null, null, new BigDecimal("25000"),
                "{\"500\":50}"
        );
        Voucher contra = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 12), LocalDate.of(2026, 4, 12),
                "SLIP-101", LocalDate.of(2026, 4, 12), hdfc.id(), hdfc.name(), "Cash deposit into HDFC",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.CR, new BigDecimal("25000"), null, null, null, null),
                        new VoucherEntry(0L, 2, hdfc.id(), hdfc.name(), DrCr.DR, new BigDecimal("25000"), null, null, "SLIP-101", LocalDate.of(2026, 4, 12))
                ),
                List.of(), VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                null, null, null, null, null, List.of(), List.of(), List.of(bankAlloc)
        ));
        assertThat(contra.bankAllocations()).hasSize(1);
        assertThat(contra.bankAllocations().getFirst().denominationJson()).isEqualTo("{\"500\":50}");

        Voucher journal = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.JOURNAL,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15),
                null, null, null, null, "Year-end statutory accrual",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, auditFee.id(), auditFee.name(), DrCr.DR, new BigDecimal("12000"), cc.id(), null, null, null),
                        new VoucherEntry(0L, 2, provisions.id(), provisions.name(), DrCr.CR, new BigDecimal("12000"), cc.id(), null, null, null)
                ),
                List.of(), VoucherTemplateMode.DOUBLE_ENTRY,
                null, null, null, "TDS: Tax Deduction at Source", null, List.of(), List.of(), List.of()
        ));
        assertThat(journal.statutoryAdjustmentReason()).isEqualTo("TDS: Tax Deduction at Source");
        assertThat(journal.entries().getFirst().costCentreId()).isEqualTo(cc.id());

        Path pdfOut = tempDir.resolve("contra-1.pdf");
        VoucherPdfExporter.export(contra, session.getProfile(), pdfOut);
        assertThat(Files.exists(pdfOut)).isTrue();
        assertThat(Files.size(pdfOut)).isGreaterThan(500L);

        companyService.shutActiveCompany();
    }
}

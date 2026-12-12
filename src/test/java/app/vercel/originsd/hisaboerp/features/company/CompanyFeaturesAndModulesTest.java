package app.vercel.originsd.hisaboerp.features.company;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.SignedAmount;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.application.CostCentreService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteCostCentreRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeaturesChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService.StockItemSaveRequest;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.ItemType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BalanceSheetReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BillsAgeingReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.CostCentreSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ProfitAndLossReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.TdsSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.TdsCalculationService;
import app.vercel.originsd.hisaboerp.features.statutory.domain.TdsCalculationService.TdsResult;
import app.vercel.originsd.hisaboerp.features.statutory.domain.TdsSection;
import app.vercel.originsd.hisaboerp.features.statutory.domain.VoucherTdsEntry;
import app.vercel.originsd.hisaboerp.features.statutory.infrastructure.SqliteTdsRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompanyFeaturesAndModulesTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initJavaFx() {
        Platform.setImplicitExit(false);
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException ignored) {
            // Toolkit already initialized
        }
    }

    private record Env(
            EventBus eventBus,
            CompanyService companyService,
            ActiveCompanySession session,
            AccountMasterService acct,
            CostCentreService ccService,
            InventoryMasterService inv,
            SqliteTdsRepository tdsRepo,
            SqliteLedgerRepository ledgerRepo,
            SqliteStockItemRepository stockRepo,
            VoucherService voucherService,
            Map<String, AccountGroup> groups
    ) {
    }

    private Env bootstrap(String name) {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        EventBus bus = new EventBus();
        CompanyService cs = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                bus
        );
        ActiveCompanySession session = cs.createCompany(
                name, "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        SqliteAccountGroupRepository groupRepo = new SqliteAccountGroupRepository(tm);
        SqliteCostCentreRepository ccRepo = new SqliteCostCentreRepository(tm);
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(tm);
        SqliteVoucherConfigRepository cfgRepo = new SqliteVoucherConfigRepository(tm);
        SqliteTdsRepository tdsRepo = new SqliteTdsRepository(tm);

        AccountMasterService acct = new AccountMasterService(
                groupRepo, ledgerRepo, ledgerRepo, tm, session.getAuditLogService());
        CostCentreService ccService = new CostCentreService(ccRepo, tm, session.getAuditLogService());
        InventoryMasterService inv = new InventoryMasterService(stockRepo, tm, session.getAuditLogService());
        VoucherService vs = new VoucherService(
                voucherRepo, voucherRepo, ledgerRepo, ledgerRepo, stockRepo,
                VoucherService.defaultStrategyRegistry(ledgerRepo, cfgRepo),
                tm, session.getAuditLogService());
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));
        return new Env(bus, cs, session, acct, ccService, inv, tdsRepo, ledgerRepo, stockRepo, vs, groups);
    }

    @Test
    void togglingFeaturesPersistsToSqliteAndPublishesCompanyFeaturesChangedEvent() throws Exception {
        Env env = bootstrap("Features Event Co");
        AtomicReference<CompanyFeatures> received = new AtomicReference<>();
        env.eventBus().subscribe(CompanyFeaturesChangedEvent.class, ev -> received.set(ev.features()));

        CompanyFeatures updated = new CompanyFeatures(
                false, true, true, false,
                true, false, false, false, false, true,
                true, "19ABCDE1234F1Z5", "Regular", "19", "West Bengal", "Quarterly",
                true, "DELM12345E", "Company"
        );
        var savedProfile = env.companyService().updateCompanyFeatures(updated);

        assertThat(received.get()).isNotNull();
        assertThat(received.get().enableBillByBill()).isFalse();
        assertThat(received.get().enableCostCentres()).isTrue();
        assertThat(received.get().enableBankingBrs()).isFalse();
        assertThat(received.get().integrateAccountsWithInventory()).isFalse();
        assertThat(received.get().blockNegativeStock()).isTrue();
        assertThat(received.get().enableTds()).isTrue();
        assertThat(received.get().tdsTan()).isEqualTo("DELM12345E");
        assertThat(savedProfile.gstin()).isEqualTo("19ABCDE1234F1Z5");

        // Re-open company from disk to verify SQLite persistence
        ActiveCompanySession reopened = env.companyService().openCompany(env.session().getCompanyDirectory());
        CompanyFeatures reloaded = CompanyFeatures.fromProfile(reopened.getProfile());
        assertThat(reloaded.enableCostCentres()).isTrue();
        assertThat(reloaded.enableTds()).isTrue();
        assertThat(reloaded.integrateAccountsWithInventory()).isFalse();
        assertThat(reloaded.tdsTan()).isEqualTo("DELM12345E");

        FXMLLoader loader = new FXMLLoader(getClass().getResource(
                "/app/vercel/originsd/hisaboerp/features/company/CompanyFeaturesDialog.fxml"));
        Parent root = loader.load();
        assertThat(root).isNotNull();
    }

    @Test
    void costCentreAllocationValidationAndSummaryRollupWorkEndToEnd() {
        Env env = bootstrap("Cost Centre Co");
        CostCentre salesDept = env.ccService().createCostCentre("Sales Dept", null, "Department");
        CostCentre bankura = env.ccService().createCostCentre("Bankura Branch", null, "Branch");

        // Mismatched BigDecimal allocation must fail
        assertThatThrownBy(() -> CostCentreService.validateAllocations(
                new BigDecimal("1000.00"),
                List.of(
                        new CostCentreAllocation(0L, 0L, null, 1L, salesDept.id(), salesDept.name(), DrCr.DR, new BigDecimal("600.00")),
                        new CostCentreAllocation(0L, 0L, null, 1L, bankura.id(), bankura.name(), DrCr.DR, new BigDecimal("399.99"))
                )
        )).isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("must equal ledger line amount");

        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger rentExpense = env.acct().createLedger("Office Rent",
                env.groups().get("Indirect Expenses").id(), BigDecimal.ZERO, DrCr.DR, null, "19");

        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PAYMENT,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, null, null, "Rent split",
                new BigDecimal("10000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rentExpense.id(), rentExpense.name(), DrCr.DR, new BigDecimal("10000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("10000.00"), null, null, null, null)
                ),
                List.of(),
                VoucherTemplateMode.DOUBLE_ENTRY,
                null, null, null, null, null,
                List.of(), List.of(), List.of(),
                List.of(
                        new CostCentreAllocation(0L, 0L, null, rentExpense.id(), salesDept.id(), salesDept.name(), DrCr.DR, new BigDecimal("6000.00")),
                        new CostCentreAllocation(0L, 0L, null, rentExpense.id(), bankura.id(), bankura.name(), DrCr.DR, new BigDecimal("4000.00"))
                ),
                List.of()
        ));

        CostCentreSummaryReportGenerator ccGen = new CostCentreSummaryReportGenerator(env.session().getTransactionManager());
        ReportResult summary = ccGen.generate(new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(summary.totalDebit()).isEqualByComparingTo("10000.00");
        assertThat(summary.rows()).hasSize(2);
    }

    @Test
    void tdsCalculationEnforcesSection206AAAndPostsBalancedTdsSummary() {
        Env env = bootstrap("TDS Test Co");
        List<TdsSection> sections = env.tdsRepo().listActiveSections();
        TdsSection sec194J = sections.stream().filter(s -> "194J".equalsIgnoreCase(s.sectionCode())).findFirst().orElseThrow();

        // 1. Valid PAN -> 10%
        TdsResult validRes = TdsCalculationService.calculate(new BigDecimal("50000"), sec194J, "Company", "ABCDE1234F");
        assertThat(validRes.panMissing206aa()).isFalse();
        assertThat(validRes.appliedRate()).isEqualByComparingTo("10.0000");
        assertThat(validRes.tdsAmount()).isEqualByComparingTo("5000.0000");
        assertThat(validRes.netPayable()).isEqualByComparingTo("45000.0000");

        // 2. Missing PAN -> Section 206AA 20%
        TdsResult missingPanRes = TdsCalculationService.calculate(new BigDecimal("50000"), sec194J, "Company", null);
        assertThat(missingPanRes.panMissing206aa()).isTrue();
        assertThat(missingPanRes.appliedRate()).isEqualByComparingTo("20.0000");
        assertThat(missingPanRes.tdsAmount()).isEqualByComparingTo("10000.0000");
        assertThat(missingPanRes.netPayable()).isEqualByComparingTo("40000.0000");

        Ledger legalFees = env.acct().createLedger("Legal Consultancy",
                env.groups().get("Indirect Expenses").id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger consultant = env.acct().createLedger("NoPan Consultant",
                env.groups().get("Sundry Creditors").id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger tdsPayable = env.acct().createLedger("TDS Payable 194J",
                env.groups().get("Duties & Taxes").id(), BigDecimal.ZERO, DrCr.CR, null, "19");

        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.JOURNAL,
                LocalDate.of(2026, 4, 20), LocalDate.of(2026, 4, 20),
                null, null, consultant.id(), consultant.name(), "Legal bill with 206AA TDS",
                new BigDecimal("50000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, legalFees.id(), legalFees.name(), DrCr.DR, new BigDecimal("50000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, consultant.id(), consultant.name(), DrCr.CR, missingPanRes.netPayable(), null, null, null, null),
                        new VoucherEntry(0L, 3, tdsPayable.id(), tdsPayable.name(), DrCr.CR, missingPanRes.tdsAmount(), null, null, null, null)
                ),
                List.of(),
                VoucherTemplateMode.DOUBLE_ENTRY,
                null, null, null, null, null,
                List.of(), List.of(), List.of(), List.of(),
                List.of(new VoucherTdsEntry(0L, 0L, consultant.id(), tdsPayable.id(), sec194J.id(),
                        sec194J.sectionCode(), null, missingPanRes.grossAmount(),
                        missingPanRes.appliedRate(), missingPanRes.tdsAmount(), true, false))
        ));

        TdsSummaryReportGenerator tdsGen = new TdsSummaryReportGenerator(env.session().getTransactionManager());
        ReportResult tdsReport = tdsGen.generate(new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(tdsReport.totalDebit()).isEqualByComparingTo("50000.00");
        assertThat(tdsReport.totalCredit()).isEqualByComparingTo("10000.00");
        assertThat(tdsReport.rows().getFirst().category()).contains("206AA 20%");
    }

    @Test
    void creditLimitAndBillsAgeingAndInventoryIntegrationToggleWorkAccurately() {
        Env env = bootstrap("Credit & Integration Co");
        Ledger debtor = env.acct().createLedger(new AccountMasterService.LedgerSaveRequest(
                "Credit Buyer", null, env.groups().get("Sundry Debtors").id(),
                BigDecimal.ZERO, DrCr.DR, GstRegistrationType.REGULAR, null, null,
                "19", "West Bengal", null, null, null,
                true, 30, new BigDecimal("5000.00"),
                null, null, null, null, null, null, null, BigDecimal.ZERO, false, null, false
        ));
        Ledger salesLedger = env.acct().createLedger("Sales A/c",
                env.groups().get("Sales Accounts").id(), BigDecimal.ZERO, DrCr.CR, null, "19");

        // Projected balance = 7,500 > Credit Limit 5,000 -> exceeds by 2,500
        SignedAmount projected = env.ledgerRepo().getLedgerBalance(debtor.id(), null, null)
                .add(SignedAmount.of(new BigDecimal("7500.00"), DrCr.DR));
        assertThat(projected.magnitude()).isGreaterThan(debtor.creditLimit());

        // Post bill on 2026-04-01 and verify Bills Receivable Ageing on 2026-05-15 (44 days -> 31-60 days)
        env.voucherService().postVoucher(new Voucher(
                0L, "INV-AGE-1", 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1),
                null, null, debtor.id(), debtor.name(), "Credit sale",
                new BigDecimal("4000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, debtor.id(), debtor.name(), DrCr.DR, new BigDecimal("4000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesLedger.id(), salesLedger.name(), DrCr.CR, new BigDecimal("4000.00"), null, null, null, null)
                ),
                List.of(), VoucherTemplateMode.ACCOUNTING_INVOICE,
                null, null, null, null, null, List.of(),
                List.of(new BillAllocation(0L, 0L, null, debtor.id(), debtor.name(),
                        BillRefType.NEW_REF, "INV-AGE-1", LocalDate.of(2026, 4, 1),
                        LocalDate.of(2026, 5, 1), DrCr.DR, new BigDecimal("4000.00"), null)),
                List.of()
        ));

        BillsAgeingReportGenerator ageingGen = new BillsAgeingReportGenerator(
                ReportType.BILLS_RECEIVABLE_AGEING, env.session().getTransactionManager());
        ReportResult ageing = ageingGen.generate(new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 5, 15), null, true));
        assertThat(ageing.totalDebit()).isEqualByComparingTo("4000.00");
        assertThat(ageing.rows().getFirst().category()).contains("31-60 days");

        // Inventory Integration ON vs OFF in P&L & Balance Sheet
        UnitOfMeasure pcs = env.inv().listUnits().stream()
                .filter(u -> "Pcs".equalsIgnoreCase(u.symbol())).findFirst().orElseThrow();
        StockGroup primary = env.inv().listStockGroups().getFirst();
        Godown mainLoc = env.inv().listGodowns().getFirst();
        StockItem item = env.inv().createStockItem(new StockItemSaveRequest(
                ItemType.GOODS, "Router", "RTR-1", primary.id(), pcs.id(), null,
                BigDecimal.ONE, BigDecimal.ONE, GstTaxability.TAXABLE, "8517",
                new BigDecimal("18"), BigDecimal.ZERO, new BigDecimal("1000"), new BigDecimal("1500"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, mainLoc.id()
        ));
        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger purchaseLedger = env.acct().createLedger("Purchase A/c",
                env.groups().get("Purchase Accounts").id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                "SUP-9", LocalDate.of(2026, 4, 10), null, null, "Buy routers",
                new BigDecimal("10000"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, purchaseLedger.id(), purchaseLedger.name(), DrCr.DR, new BigDecimal("10000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("10000"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), mainLoc.id(), MovementType.IN,
                        new BigDecimal("10"), new BigDecimal("1000"), BigDecimal.ZERO, new BigDecimal("10000"),
                        "8517", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));

        var tm = env.session().getTransactionManager();
        ReportFilter fyFilter = new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true);
        ProfitAndLossReportGenerator pnlGen = new ProfitAndLossReportGenerator(tm, env.stockRepo());
        BalanceSheetReportGenerator bsGen = new BalanceSheetReportGenerator(tm, pnlGen);

        // Integration ON: Closing Stock 10,000 included
        assertThat(pnlGen.generate(fyFilter).rows().stream().map(ReportRow::particulars)).contains("Closing Stock");
        assertThat(bsGen.generate(fyFilter).rows().stream().map(ReportRow::particulars)).contains("Closing Stock");

        // Turn Integrate Accounts with Inventory OFF
        CompanyFeatures cur = CompanyFeatures.fromProfile(env.session().getProfile());
        env.companyService().updateCompanyFeatures(new CompanyFeatures(
                cur.enableBillByBill(), cur.enableCostCentres(), cur.enableCreditLimitChecks(), cur.enableBankingBrs(),
                true, false, cur.enableMultipleGodowns(), cur.enableAlternateUnits(),
                cur.enableSeparateDiscountCol(), cur.blockNegativeStock(),
                cur.enableGst(), cur.gstin(), cur.gstRegType(), cur.stateCode(), cur.stateName(),
                cur.gstPeriodicity(), cur.enableTds(), cur.tdsTan(), cur.tdsDeductorType()
        ));
        assertThat(pnlGen.generate(fyFilter).rows().stream().map(ReportRow::particulars)).doesNotContain("Closing Stock");
        assertThat(bsGen.generate(fyFilter).rows().stream().map(ReportRow::particulars)).doesNotContain("Closing Stock");
    }
}

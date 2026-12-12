package app.vercel.originsd.hisaboerp.features.inventory;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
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
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService.StockItemSaveRequest;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.ItemType;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockGroup;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitConversionService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BalanceSheetReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.Gstr1HsnSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ItemStockLedgerReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ProfitAndLossReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.StockSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.InventoryMovementMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine.LineKind;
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
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InventoryUpgradeTest {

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
            ActiveCompanySession session,
            AccountMasterService acct,
            InventoryMasterService inv,
            SqliteLedgerRepository ledgerRepo,
            SqliteStockItemRepository stockRepo,
            SqliteVoucherRepository voucherRepo,
            VoucherService voucherService,
            Map<String, AccountGroup> groups
    ) {
    }

    private Env bootstrap(String companyName) {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService cs = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = cs.createCompany(
                companyName, "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        SqliteAccountGroupRepository groupRepo = new SqliteAccountGroupRepository(tm);
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(tm);
        SqliteVoucherConfigRepository cfgRepo = new SqliteVoucherConfigRepository(tm);

        AccountMasterService acct = new AccountMasterService(
                groupRepo, ledgerRepo, ledgerRepo, tm, session.getAuditLogService());
        InventoryMasterService inv = new InventoryMasterService(
                stockRepo, tm, session.getAuditLogService());
        VoucherService vs = new VoucherService(
                voucherRepo, voucherRepo, ledgerRepo, ledgerRepo, stockRepo,
                VoucherService.defaultStrategyRegistry(ledgerRepo, cfgRepo),
                tm, session.getAuditLogService());
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));
        return new Env(session, acct, inv, ledgerRepo, stockRepo, voucherRepo, vs, groups);
    }

    private Ledger createLedger(Env env, String name, String groupName) {
        AccountGroup g = env.groups().get(groupName);
        return env.acct().createLedger(name, g.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
    }

    @Test
    void unitConversionServiceConvertsAlternateUnitsAndFormatsDualDisplayAccurately() {
        StockItem boxItem = new StockItem(
                1L, "Widget", null, 1L, "Primary",
                2L, "Pcs", "8471", GstTaxability.TAXABLE, new BigDecimal("18"),
                new BigDecimal("9"), new BigDecimal("9"), new BigDecimal("18"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, true,
                ItemType.GOODS, "WID-01", 3L, "Box",
                new BigDecimal("1"), new BigDecimal("12"),
                BigDecimal.ZERO, new BigDecimal("100"), new BigDecimal("150"),
                BigDecimal.ZERO, 1L
        );

        // 2.5 Boxes -> 30 Pcs
        BigDecimal baseQty = UnitConversionService.toBaseQty(new BigDecimal("2.5"), 3L, boxItem);
        assertThat(baseQty).isEqualByComparingTo("30.0000");

        // 30 Pcs -> 2.5 Boxes
        BigDecimal altQty = UnitConversionService.fromBaseQty(new BigDecimal("30"), 3L, boxItem);
        assertThat(altQty).isEqualByComparingTo("2.5000");

        // Rate conversion: 100 per Pc -> 1200 per Box
        BigDecimal boxRate = UnitConversionService.convertRateForUnit(
                new BigDecimal("100"), 3L, boxItem);
        assertThat(boxRate).isEqualByComparingTo("1200.0000");

        // Dual format: 24 Pcs -> "24 Pcs (2 Box)"
        String formatted = UnitConversionService.formatDualUnitQty(new BigDecimal("24"), boxItem);
        assertThat(formatted).isEqualTo("24 Pcs (2 Box)");
    }

    @Test
    void weightedAverageCostUpdatesAcrossOpeningPurchasesSalesAlterAndCancel() {
        Env env = bootstrap("WAC Test Co");
        UnitOfMeasure pcs = env.inv().listUnits().stream()
                .filter(u -> "Pcs".equalsIgnoreCase(u.symbol())).findFirst().orElseThrow();
        StockGroup primary = env.inv().listStockGroups().getFirst();
        Godown mainLoc = env.inv().listGodowns().getFirst();

        StockItem item = env.inv().createStockItem(new StockItemSaveRequest(
                ItemType.GOODS, "SSD 1TB", "SSD-1T", primary.id(), pcs.id(), null,
                BigDecimal.ONE, BigDecimal.ONE, GstTaxability.TAXABLE, "8471",
                new BigDecimal("18"), BigDecimal.ZERO, new BigDecimal("4000"), new BigDecimal("5500"),
                new BigDecimal("2"), new BigDecimal("10"), new BigDecimal("100"), mainLoc.id()
        ));
        // Opening: 10 @ 100 = 1000
        assertThat(item.currentQty()).isEqualByComparingTo("10");
        assertThat(item.currentValue()).isEqualByComparingTo("1000.00");

        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger purchaseLedger = createLedger(env, "Purchase A/c", "Purchase Accounts");
        Ledger salesLedger = createLedger(env, "Sales A/c", "Sales Accounts");

        // Purchase 10 @ 200 = 2000 -> Total 20, Value 3000, Avg Cost = 150
        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 2),
                "PUR-1", LocalDate.of(2026, 4, 2), null, null, "Buy 10 @ 200",
                new BigDecimal("2000"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, purchaseLedger.id(), purchaseLedger.name(), DrCr.DR, new BigDecimal("2000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("2000"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), mainLoc.id(), MovementType.IN,
                        new BigDecimal("10"), new BigDecimal("200"), BigDecimal.ZERO, new BigDecimal("2000"),
                        "8471", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));
        StockItem afterPurchase = env.inv().listActiveItems().stream()
                .filter(i -> i.id() == item.id()).findFirst().orElseThrow();
        assertThat(afterPurchase.currentQty()).isEqualByComparingTo("20");
        assertThat(afterPurchase.weightedAverageCost()).isEqualByComparingTo("150.0000");
        assertThat(afterPurchase.currentValue()).isEqualByComparingTo("3000.00");

        // Sale 4 @ 300 (selling price 1200) -> Closing Qty = 16, Avg Cost = 150, Closing Value = 2400
        Voucher sale = env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 3), LocalDate.of(2026, 4, 3),
                null, null, null, null, "Sell 4",
                new BigDecimal("1200"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("1200"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesLedger.id(), salesLedger.name(), DrCr.CR, new BigDecimal("1200"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), mainLoc.id(), MovementType.OUT,
                        new BigDecimal("4"), new BigDecimal("300"), BigDecimal.ZERO, new BigDecimal("1200"),
                        "8471", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));
        StockItem afterSale = env.inv().listActiveItems().stream()
                .filter(i -> i.id() == item.id()).findFirst().orElseThrow();
        assertThat(afterSale.currentQty()).isEqualByComparingTo("16");
        assertThat(afterSale.weightedAverageCost()).isEqualByComparingTo("150.0000");
        assertThat(afterSale.currentValue()).isEqualByComparingTo("2400.00");

        // Alter Sale from 4 to 6 -> Closing Qty = 14, Closing Value = 2100
        env.voucherService().updateVoucher(sale.id(), new Voucher(
                sale.id(), sale.voucherNumber(), sale.voucherTypeId(), VoucherParentType.SALES,
                LocalDate.of(2026, 4, 3), LocalDate.of(2026, 4, 3),
                null, null, null, null, "Sell 6",
                new BigDecimal("1800"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("1800"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesLedger.id(), salesLedger.name(), DrCr.CR, new BigDecimal("1800"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), mainLoc.id(), MovementType.OUT,
                        new BigDecimal("6"), new BigDecimal("300"), BigDecimal.ZERO, new BigDecimal("1800"),
                        "8471", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));
        StockItem afterAlter = env.inv().listActiveItems().stream()
                .filter(i -> i.id() == item.id()).findFirst().orElseThrow();
        assertThat(afterAlter.currentQty()).isEqualByComparingTo("14");
        assertThat(afterAlter.currentValue()).isEqualByComparingTo("2100.00");

        // Cancel Sale -> Restores back to Qty 20, Value 3000
        env.voucherService().cancelVoucher(sale.id());
        StockItem afterCancel = env.inv().listActiveItems().stream()
                .filter(i -> i.id() == item.id()).findFirst().orElseThrow();
        assertThat(afterCancel.currentQty()).isEqualByComparingTo("20");
        assertThat(afterCancel.currentValue()).isEqualByComparingTo("3000.00");
    }

    @Test
    void tradingPnLAndBalanceSheetReflectOpeningAndClosingStockAccurately() {
        Env env = bootstrap("Trading Stock Co");
        UnitOfMeasure pcs = env.inv().listUnits().stream()
                .filter(u -> "Pcs".equalsIgnoreCase(u.symbol())).findFirst().orElseThrow();
        StockGroup primary = env.inv().listStockGroups().getFirst();
        Godown mainLoc = env.inv().listGodowns().getFirst();

        StockItem item = env.inv().createStockItem(new StockItemSaveRequest(
                ItemType.GOODS, "Server Rack", "SR-01", primary.id(), pcs.id(), null,
                BigDecimal.ONE, BigDecimal.ONE, GstTaxability.TAXABLE, "8537",
                new BigDecimal("18"), BigDecimal.ZERO, new BigDecimal("10000"), new BigDecimal("12500"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, mainLoc.id()
        ));

        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger purchaseLedger = createLedger(env, "Purchase A/c", "Purchase Accounts");

        // Purchase 10 units @ 10,000 = 1,00,000 with zero sales
        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                "SUP-1", LocalDate.of(2026, 4, 10), null, null, "Purchase 100k",
                new BigDecimal("100000"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, purchaseLedger.id(), purchaseLedger.name(), DrCr.DR, new BigDecimal("100000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("100000"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), mainLoc.id(), MovementType.IN,
                        new BigDecimal("10"), new BigDecimal("10000"), BigDecimal.ZERO, new BigDecimal("100000"),
                        "8537", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));

        var tm = env.session().getTransactionManager();
        ReportFilter filter = new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true);

        ProfitAndLossReportGenerator pnlGen = new ProfitAndLossReportGenerator(tm, env.stockRepo());
        BigDecimal netProfit = pnlGen.computeNetProfit(filter);
        assertThat(netProfit).isEqualByComparingTo("0.00");

        ReportResult pnl = pnlGen.generate(filter);
        assertThat(pnl.rows().stream().map(ReportRow::particulars))
                .contains("Closing Stock");

        BalanceSheetReportGenerator bsGen = new BalanceSheetReportGenerator(tm, pnlGen);
        ReportResult bs = bsGen.generate(filter);
        ReportRow closingStockRow = bs.rows().stream()
                .filter(r -> "Closing Stock".equals(r.particulars()))
                .findFirst()
                .orElseThrow();
        assertThat(closingStockRow.debitAmount()).isEqualByComparingTo("100000.00");
        assertThat(closingStockRow.category()).isEqualTo("Current Assets (Inventory)");

        StockSummaryReportGenerator stockSumGen = new StockSummaryReportGenerator(env.stockRepo());
        ReportResult stockSummary = stockSumGen.generate(filter);
        assertThat(stockSummary.totalCredit()).isEqualByComparingTo("100000.00");

        ItemStockLedgerReportGenerator itemLedgerGen = new ItemStockLedgerReportGenerator(env.stockRepo(), tm);
        ReportResult itemLedger = itemLedgerGen.generate(
                new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), item.id(), true));
        assertThat(itemLedger.totalDebit()).isEqualByComparingTo("10");
    }

    @Test
    void serviceItemsPostGstAndRevenueWithoutStockMovementsAndPopulateHsnSummary() {
        Env env = bootstrap("Service & HSN Co");
        UnitOfMeasure hrs = env.inv().listUnits().stream()
                .filter(u -> "Hrs".equalsIgnoreCase(u.symbol())).findFirst().orElseThrow();
        StockGroup primary = env.inv().listStockGroups().getFirst();

        StockItem serviceItem = env.inv().createStockItem(new StockItemSaveRequest(
                ItemType.SERVICE, "ERP Consulting", "SVC-01", primary.id(), hrs.id(), null,
                BigDecimal.ONE, BigDecimal.ONE, GstTaxability.TAXABLE, "998314",
                new BigDecimal("18"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("2000"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null
        ));
        assertThat(serviceItem.isService()).isTrue();

        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger salesLedger = createLedger(env, "Service Revenue", "Sales Accounts");
        Ledger cgstLedger = createLedger(env, "Output CGST", "Duties & Taxes");
        Ledger sgstLedger = createLedger(env, "Output SGST", "Duties & Taxes");

        VoucherItemLine line = new VoucherItemLine(
                0L, 1, LineKind.ITEM, serviceItem.id(), serviceItem.name(),
                salesLedger.id(), salesLedger.name(), null, null, "998314",
                new BigDecimal("5"), hrs.symbol(), new BigDecimal("2000"), BigDecimal.ZERO,
                new BigDecimal("10000"), new BigDecimal("18"),
                new BigDecimal("900"), new BigDecimal("900"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("11800"), hrs.id(), new BigDecimal("5"), new BigDecimal("5")
        );

        List<VoucherInventoryEntry> movements = InventoryMovementMapper.fromInvoiceItemLines(
                VoucherParentType.SALES, List.of(line), Set.of(serviceItem.id()));
        assertThat(movements).isEmpty();

        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 1),
                null, null, null, null, "Service bill",
                new BigDecimal("11800"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("11800"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesLedger.id(), salesLedger.name(), DrCr.CR, new BigDecimal("10000"), null, null, null, null),
                        new VoucherEntry(0L, 3, cgstLedger.id(), cgstLedger.name(), DrCr.CR, new BigDecimal("900"), null, null, null, null),
                        new VoucherEntry(0L, 4, sgstLedger.id(), sgstLedger.name(), DrCr.CR, new BigDecimal("900"), null, null, null, null)
                ),
                List.of(),
                VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(line), List.of(), List.of()
        ));

        Gstr1HsnSummaryReportGenerator hsnGen = new Gstr1HsnSummaryReportGenerator(env.session().getTransactionManager());
        ReportResult hsnResult = hsnGen.generate(
                new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true));
        assertThat(hsnResult.rows()).anySatisfy(r -> {
            assertThat(r.particulars()).contains("998314");
            assertThat(r.debitAmount()).isEqualByComparingTo("10000.00");
            assertThat(r.creditAmount()).isEqualByComparingTo("11800.00");
        });
    }

    @Test
    void safeDeleteGuardsBlockDeletingUsedMastersAndFxmlLoadsCleanly() throws Exception {
        Env env = bootstrap("Delete Guard Co");
        UnitOfMeasure customUnit = env.inv().getOrCreateUnit("Tin", "Tins", "BOX", 0);
        StockGroup customGroup = env.inv().getOrCreateStockGroup("Edible Oils", null, "1512", new BigDecimal("5"));
        Godown customGodown = env.inv().getOrCreateGodown("North Depot", "Sector 5");

        StockItem item = env.inv().createStockItem(new StockItemSaveRequest(
                ItemType.GOODS, "Mustard Oil", "OIL-1", customGroup.id(), customUnit.id(), null,
                BigDecimal.ONE, BigDecimal.ONE, GstTaxability.TAXABLE, "1512",
                new BigDecimal("5"), BigDecimal.ZERO, new BigDecimal("150"), new BigDecimal("180"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, customGodown.id()
        ));

        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger purchaseLedger = createLedger(env, "Purchase A/c", "Purchase Accounts");
        env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15),
                "SUP-2", LocalDate.of(2026, 4, 15), null, null, "Oil purchase",
                new BigDecimal("1500"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, purchaseLedger.id(), purchaseLedger.name(), DrCr.DR, new BigDecimal("1500"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("1500"), null, null, null, null)
                ),
                List.of(new VoucherInventoryEntry(0L, 1, item.id(), item.name(), customGodown.id(), MovementType.IN,
                        new BigDecimal("10"), new BigDecimal("150"), BigDecimal.ZERO, new BigDecimal("1500"),
                        "1512", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        ));

        assertThatThrownBy(() -> env.inv().deleteStockItem(item.id()))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("used in");
        assertThatThrownBy(() -> env.inv().deleteUnit(customUnit.id()))
                .isInstanceOf(AccountingValidationException.class);
        assertThatThrownBy(() -> env.inv().deleteStockGroup(customGroup.id()))
                .isInstanceOf(AccountingValidationException.class);
        assertThatThrownBy(() -> env.inv().deleteGodown(customGodown.id()))
                .isInstanceOf(AccountingValidationException.class);

        FXMLLoader loader = new FXMLLoader(getClass().getResource(
                "/app/vercel/originsd/hisaboerp/features/inventory/InventoryMasterView.fxml"));
        Parent root = loader.load();
        assertThat(root).isNotNull();
        assertThat(MoneyUtils.scaleDisplay(new BigDecimal("100.005"))).isEqualByComparingTo("100.01");
    }
}

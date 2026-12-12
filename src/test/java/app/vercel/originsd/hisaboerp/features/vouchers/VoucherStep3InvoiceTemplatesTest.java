package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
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
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.application.BillAllocationService;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.InvoiceTaxSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.LineTaxResult;
import app.vercel.originsd.hisaboerp.features.vouchers.application.InventoryMovementMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.NoteReason;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine.LineKind;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.AccountingInvoiceVoucherController;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.InvoicePostingHelper;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.ItemInvoiceVoucherController;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherTemplateFactory;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherStep3InvoiceTemplatesTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initToolkit() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
            latch.await(5, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            // Already started
        }
    }

    @Test
    void loadsItemAndAccountingInvoiceFxmlTemplatesAndPostsPurchaseSalesNotesWithGstAndStock() {
        VoucherTemplateFactory factory = new VoucherTemplateFactory();
        var itemLoaded = factory.load(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(itemLoaded.controller()).isInstanceOf(ItemInvoiceVoucherController.class);
        assertThat(itemLoaded.controller().getMode()).isEqualTo(VoucherTemplateMode.ITEM_INVOICE);

        var acctLoaded = factory.load(VoucherTemplateMode.ACCOUNTING_INVOICE);
        assertThat(acctLoaded.controller()).isInstanceOf(AccountingInvoiceVoucherController.class);
        assertThat(acctLoaded.controller().getMode()).isEqualTo(VoucherTemplateMode.ACCOUNTING_INVOICE);

        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Step3 Invoice Co", "West Bengal", "19", "19ABCDE1234F1Z5", LocalDate.of(2026, 4, 1)
        );
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(tm),
                ledgerRepo, ledgerRepo, tm, session.getAuditLogService()
        );
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        InventoryMasterService invService = new InventoryMasterService(stockRepo, tm, session.getAuditLogService());

        AccountGroup creditors = acct.listAllGroups().stream().filter(g -> g.name().equals("Sundry Creditors")).findFirst().orElseThrow();
        AccountGroup debtors = acct.listAllGroups().stream().filter(g -> g.name().equals("Sundry Debtors")).findFirst().orElseThrow();
        AccountGroup purchGrp = acct.listAllGroups().stream().filter(g -> g.name().equals("Purchase Accounts")).findFirst().orElseThrow();
        AccountGroup salesGrp = acct.listAllGroups().stream().filter(g -> g.name().equals("Sales Accounts")).findFirst().orElseThrow();
        AccountGroup taxGrp = acct.listAllGroups().stream().filter(g -> g.name().equals("Duties & Taxes")).findFirst().orElseThrow();

        Ledger supplier = acct.createLedger("Delta Wholesale", creditors.id(), BigDecimal.ZERO, DrCr.CR, "27AABCU9603R1ZM", "27");
        Ledger customer = acct.createLedger("Eastern Traders", debtors.id(), BigDecimal.ZERO, DrCr.DR, "19AABCU9603R1ZK", "19");
        Ledger purchaseAc = acct.createLedger("GST Purchases", purchGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger salesAc = acct.createLedger("GST Sales", salesGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger inputIgst = acct.createLedger("Input IGST", taxGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger outputCgst = acct.createLedger("Output CGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger outputSgst = acct.createLedger("Output SGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");

        UnitOfMeasure pcs = invService.listUnits().stream().filter(u -> u.symbol().equals("Pcs")).findFirst().orElseThrow();
        StockItem router = invService.createStockItem(
                "WiFi 6 Router", null, pcs.id(), "8517", GstTaxability.TAXABLE,
                new BigDecimal("18"), BigDecimal.ZERO, new BigDecimal("2000")
        );

        SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(tm);
        SqliteVoucherConfigRepository configRepo = new SqliteVoucherConfigRepository(tm);
        VoucherService voucherService = new VoucherService(
                voucherRepo, voucherRepo, ledgerRepo, ledgerRepo, stockRepo,
                VoucherService.defaultStrategyRegistry(ledgerRepo, configRepo),
                tm, session.getAuditLogService()
        );
        VoucherPostingOrchestrator orchestrator = new VoucherPostingOrchestrator(
                voucherService, new BillAllocationService(voucherRepo)
        );

        // 1. Inter-State Purchase Item Invoice (Supplier in 27, Company in 19 -> Input IGST)
        LineTaxResult purchTax = GstTaxCalculator.calculateLine(
                new BigDecimal("10"), new BigDecimal("2000"), BigDecimal.ZERO, new BigDecimal("18"), "19", "27");
        VoucherItemLine purchLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, router.id(), router.name(),
                purchaseAc.id(), purchaseAc.name(), null, null, "8517",
                new BigDecimal("10"), "Pcs", new BigDecimal("2000"), BigDecimal.ZERO,
                purchTax.taxableValue(), new BigDecimal("18"),
                purchTax.cgstAmount(), purchTax.sgstAmount(), purchTax.igstAmount(),
                MoneyUtils.ZERO, purchTax.totalAmount()
        );
        InvoiceTaxSummary purchSummary = GstTaxCalculator.calculateInvoiceSummary(
                List.of(purchLine), MoneyUtils.ZERO, "19", "27");
        List<VoucherEntry> purchEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.PURCHASE, supplier, purchaseAc, List.of(purchLine), purchSummary,
                null, null, inputIgst, null
        );
        DoubleEntryValidator.validate(purchEntries.stream().map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount())).toList());

        Voucher savedPurch = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                "SUP-INV-42", LocalDate.of(2026, 4, 10),
                supplier.id(), supplier.name(), "Purchased 10 routers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "27",
                purchEntries, InventoryMovementMapper.fromInvoiceItemLines(VoucherParentType.PURCHASE, List.of(purchLine)),
                VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(purchLine), List.of(), List.of()
        ));
        assertThat(savedPurch.billAllocations().getFirst().billName()).isEqualTo("SUP-INV-42");
        assertThat(savedPurch.billAllocations().getFirst().refType()).isEqualTo(BillRefType.NEW_REF);
        assertThat(stockRepo.findItemById(router.id()).orElseThrow().currentQty()).isEqualByComparingTo("10.0000");
        assertThat(voucherRepo.findLastItemRate(router.id(), VoucherParentType.PURCHASE))
                .isPresent().get().satisfies(r -> assertThat(r).isEqualByComparingTo("2000.0000"));

        // 2. Intra-State Sales Item Invoice (Customer in 19 -> Output CGST + SGST, 10% discount)
        LineTaxResult salesTax = GstTaxCalculator.calculateLine(
                new BigDecimal("4"), new BigDecimal("3000"), new BigDecimal("10"), new BigDecimal("18"), "19", "19");
        VoucherItemLine salesLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, router.id(), router.name(),
                salesAc.id(), salesAc.name(), null, null, "8517",
                new BigDecimal("4"), "Pcs", new BigDecimal("3000"), new BigDecimal("10"),
                salesTax.taxableValue(), new BigDecimal("18"),
                salesTax.cgstAmount(), salesTax.sgstAmount(), salesTax.igstAmount(),
                MoneyUtils.ZERO, salesTax.totalAmount()
        );
        InvoiceTaxSummary salesSummary = GstTaxCalculator.calculateInvoiceSummary(
                List.of(salesLine), MoneyUtils.ZERO, "19", "19");
        List<VoucherEntry> salesEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.SALES, customer, salesAc, List.of(salesLine), salesSummary,
                outputCgst, outputSgst, null, null
        );

        Voucher savedSales = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 12), LocalDate.of(2026, 4, 12),
                null, null, customer.id(), customer.name(), "Sold 4 routers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                salesEntries, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(salesLine), List.of(), List.of()
        ));
        // 4 * 3000 * 0.9 = 10800 + 18% GST (1944) = 12744
        assertThat(savedSales.totalAmount()).isEqualByComparingTo("12744.0000");
        assertThat(stockRepo.findItemById(router.id()).orElseThrow().currentQty()).isEqualByComparingTo("6.0000");

        // 3. Credit Note (Sales Return of 1 unit) reverses stock (+1 -> 7) and links Against Ref
        LineTaxResult cnTax = GstTaxCalculator.calculateLine(
                new BigDecimal("1"), new BigDecimal("3000"), new BigDecimal("10"), new BigDecimal("18"), "19", "19");
        VoucherItemLine cnLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, router.id(), router.name(),
                salesAc.id(), salesAc.name(), null, null, "8517",
                new BigDecimal("1"), "Pcs", new BigDecimal("3000"), new BigDecimal("10"),
                cnTax.taxableValue(), new BigDecimal("18"),
                cnTax.cgstAmount(), cnTax.sgstAmount(), cnTax.igstAmount(),
                MoneyUtils.ZERO, cnTax.totalAmount()
        );
        InvoiceTaxSummary cnSummary = GstTaxCalculator.calculateInvoiceSummary(
                List.of(cnLine), MoneyUtils.ZERO, "19", "19");
        List<VoucherEntry> cnEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.CREDIT_NOTE, customer, salesAc, List.of(cnLine), cnSummary,
                outputCgst, outputSgst, null, null
        );
        orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.CREDIT_NOTE,
                LocalDate.of(2026, 4, 14), LocalDate.of(2026, 4, 14),
                null, null, customer.id(), customer.name(), "1 unit returned",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                cnEntries, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                savedSales.voucherNumber(), savedSales.voucherDate(), NoteReason.SALES_PURCHASE_RETURN.getDisplayName(),
                null, null, List.of(cnLine), List.of(), List.of()
        ));
        assertThat(stockRepo.findItemById(router.id()).orElseThrow().currentQty()).isEqualByComparingTo("7.0000");
        assertThat(orchestrator.findPendingBills(customer.id()).getFirst().pendingAmount())
                .isEqualByComparingTo("9558.0000"); // 12744 - 3186

        companyService.shutActiveCompany();
    }
}

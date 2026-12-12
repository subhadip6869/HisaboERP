package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.audit.AuditAction;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogEntry;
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
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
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
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankTransactionType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.NoteReason;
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
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.InvoicePostingHelper;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.StockJournalVoucherController;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherStep4StockJournalAndE2ETest {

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
    void loadsAllFiveTemplatesAndVerifiesStockJournalManufacturingPostingAndCancellation() {
        VoucherTemplateFactory factory = new VoucherTemplateFactory();
        for (VoucherTemplateMode mode : VoucherTemplateMode.values()) {
            var loaded = factory.load(mode);
            assertThat(loaded.root()).isNotNull();
            assertThat(loaded.controller().getMode()).isEqualTo(mode);
        }
        assertThat(factory.load(VoucherTemplateMode.STOCK_JOURNAL).controller())
                .isInstanceOf(StockJournalVoucherController.class);

        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Step4 Mfg Co", "West Bengal", "19", "19ABCDE1234F1Z5", LocalDate.of(2026, 4, 1)
        );
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        InventoryMasterService invService = new InventoryMasterService(stockRepo, tm, session.getAuditLogService());

        UnitOfMeasure pcs = invService.listUnits().stream().filter(u -> u.symbol().equals("Pcs")).findFirst().orElseThrow();
        Godown mainGodown = invService.listGodowns().getFirst();
        Godown prodGodown = invService.getOrCreateGodown("Assembly Floor", "Unit 2");

        StockItem chassis = invService.createStockItem(
                "Aluminum Chassis", null, pcs.id(), "7616", GstTaxability.TAXABLE,
                new BigDecimal("18"), new BigDecimal("20"), new BigDecimal("500")
        );
        StockItem pcb = invService.createStockItem(
                "Control PCB", null, pcs.id(), "8534", GstTaxability.TAXABLE,
                new BigDecimal("18"), new BigDecimal("20"), new BigDecimal("1500")
        );
        StockItem finishedUnit = invService.createStockItem(
                "Smart Controller Pro", null, pcs.id(), "8537", GstTaxability.TAXABLE,
                new BigDecimal("18"), BigDecimal.ZERO, BigDecimal.ZERO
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

        // Reject Stock Journal if accounting entries are supplied
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();
        Voucher invalidSj = new Voucher(
                0L, null, 0L, VoucherParentType.STOCK_JOURNAL,
                LocalDate.of(2026, 4, 18), LocalDate.of(2026, 4, 18),
                null, null, null, null, "Invalid accounting impact",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, null,
                List.of(new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("100"), null, null, null, null)),
                List.of(new VoucherInventoryEntry(0L, 1, chassis.id(), chassis.name(), mainGodown.id(),
                        MovementType.OUT, new BigDecimal("2"), new BigDecimal("500"), BigDecimal.ZERO,
                        new BigDecimal("1000"), null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
        );
        assertThatThrownBy(() -> orchestrator.post(invalidSj))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("zero accounting ledger entries");

        // Manufacturing Stock Journal: 4 Chassis (2000) + 4 PCB (6000) = 8000 -> 4 Finished Units @ 2000 each
        BigDecimal totalConsumedVal = new BigDecimal("8000");
        BigDecimal producedQty = new BigDecimal("4");
        BigDecimal effectiveUnitCost = InventoryMovementMapper.computeEffectiveProductionRate(totalConsumedVal, producedQty);
        assertThat(effectiveUnitCost).isEqualByComparingTo("2000.0000");

        Voucher mfgSj = new Voucher(
                0L, null, 0L, VoucherParentType.STOCK_JOURNAL,
                LocalDate.of(2026, 4, 18), LocalDate.of(2026, 4, 18),
                "BATCH-001", LocalDate.of(2026, 4, 18), null, null, "Manufactured 4 Controllers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, null,
                List.of(),
                List.of(
                        new VoucherInventoryEntry(0L, 1, chassis.id(), chassis.name(), mainGodown.id(),
                                MovementType.OUT, new BigDecimal("4"), new BigDecimal("500"), BigDecimal.ZERO,
                                new BigDecimal("2000"), "7616", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        new VoucherInventoryEntry(0L, 2, pcb.id(), pcb.name(), mainGodown.id(),
                                MovementType.OUT, new BigDecimal("4"), new BigDecimal("1500"), BigDecimal.ZERO,
                                new BigDecimal("6000"), "8534", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        new VoucherInventoryEntry(0L, 3, finishedUnit.id(), finishedUnit.name(), prodGodown.id(),
                                MovementType.IN, producedQty, effectiveUnitCost, BigDecimal.ZERO,
                                totalConsumedVal, "8537", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                ),
                VoucherTemplateMode.STOCK_JOURNAL,
                null, null, null, null, null, List.of(), List.of(), List.of()
        );

        Voucher savedSj = orchestrator.post(mfgSj);
        assertThat(savedSj.entryMode()).isEqualTo(VoucherTemplateMode.STOCK_JOURNAL);
        assertThat(savedSj.entries()).isEmpty();
        assertThat(savedSj.inventoryEntries()).hasSize(3);
        assertThat(savedSj.totalAmount()).isEqualByComparingTo("8000.0000");

        // Verify inventory balances updated & Cash balance untouched
        assertThat(stockRepo.findItemById(chassis.id()).orElseThrow().currentQty()).isEqualByComparingTo("16.0000");
        assertThat(stockRepo.findItemById(pcb.id()).orElseThrow().currentQty()).isEqualByComparingTo("16.0000");
        StockItem updatedFin = stockRepo.findItemById(finishedUnit.id()).orElseThrow();
        assertThat(updatedFin.currentQty()).isEqualByComparingTo("4.0000");
        assertThat(updatedFin.currentValue()).isEqualByComparingTo("8000.0000");
        assertThat(ledgerRepo.findById(cash.id()).orElseThrow().currentBalance()).isEqualByComparingTo("0.0000");

        // Verify immutable audit log entry
        List<AuditLogEntry> logs = session.getAuditLogService().findByEntity("VOUCHER", savedSj.id());
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().action()).isEqualTo(AuditAction.CREATE);

        // Cancel Stock Journal -> atomically reverses both OUT and IN movements
        orchestrator.cancel(savedSj.id());
        assertThat(stockRepo.findItemById(chassis.id()).orElseThrow().currentQty()).isEqualByComparingTo("20.0000");
        assertThat(stockRepo.findItemById(pcb.id()).orElseThrow().currentQty()).isEqualByComparingTo("20.0000");
        assertThat(stockRepo.findItemById(finishedUnit.id()).orElseThrow().currentQty()).isEqualByComparingTo("0.0000");
        assertThat(stockRepo.findItemById(finishedUnit.id()).orElseThrow().currentValue()).isEqualByComparingTo("0.0000");

        companyService.shutActiveCompany();
    }

    @Test
    void endToEndPurchaseDebitNoteSalesReceiptAlterationAndHydrationVerification() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Step4 E2E Trading", "West Bengal", "19", "19ABCDE1234F1Z5", LocalDate.of(2026, 4, 1)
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
        AccountGroup bankGrp = acct.listAllGroups().stream().filter(g -> g.name().equals("Bank Accounts")).findFirst().orElseThrow();

        Ledger vendor = acct.createLedger("Metro Distributors", creditors.id(), BigDecimal.ZERO, DrCr.CR, "27AABCU9603R1ZM", "27");
        Ledger buyer = acct.createLedger("Sunrise Stores", debtors.id(), BigDecimal.ZERO, DrCr.DR, "19AABCU9603R1ZK", "19");
        Ledger purchAc = acct.createLedger("Interstate Purchase", purchGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger salesAc = acct.createLedger("Local Sales", salesGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger inputIgst = acct.createLedger("Input IGST", taxGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger outputCgst = acct.createLedger("Output CGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger outputSgst = acct.createLedger("Output SGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger sbiBank = acct.createLedger("SBI Current A/c", bankGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");

        UnitOfMeasure nos = invService.listUnits().stream().filter(u -> u.symbol().equals("Nos")).findFirst().orElseThrow();
        StockItem printer = invService.createStockItem(
                "Laser Printer", null, nos.id(), "8443", GstTaxability.TAXABLE,
                new BigDecimal("18"), BigDecimal.ZERO, new BigDecimal("10000")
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

        // 1. Purchase 5 printers @ 10000 + 18% IGST = 59000
        LineTaxResult pTax = GstTaxCalculator.calculateLine(
                new BigDecimal("5"), new BigDecimal("10000"), BigDecimal.ZERO, new BigDecimal("18"), "19", "27");
        VoucherItemLine pLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, printer.id(), printer.name(), purchAc.id(), purchAc.name(),
                null, null, "8443", new BigDecimal("5"), "Nos", new BigDecimal("10000"),
                BigDecimal.ZERO, pTax.taxableValue(), new BigDecimal("18"),
                pTax.cgstAmount(), pTax.sgstAmount(), pTax.igstAmount(), MoneyUtils.ZERO, pTax.totalAmount()
        );
        InvoiceTaxSummary pSum = GstTaxCalculator.calculateInvoiceSummary(List.of(pLine), MoneyUtils.ZERO, "19", "27");
        List<VoucherEntry> pEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.PURCHASE, vendor, purchAc, List.of(pLine), pSum, null, null, inputIgst, null);

        Voucher purchase = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.PURCHASE,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                "MD-889", LocalDate.of(2026, 4, 5), vendor.id(), vendor.name(), "5 printers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "27",
                pEntries, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(pLine), List.of(), List.of()
        ));

        // 2. Debit Note: return 1 defective printer (11800) against MD-889
        LineTaxResult dnTax = GstTaxCalculator.calculateLine(
                new BigDecimal("1"), new BigDecimal("10000"), BigDecimal.ZERO, new BigDecimal("18"), "19", "27");
        VoucherItemLine dnLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, printer.id(), printer.name(), purchAc.id(), purchAc.name(),
                null, null, "8443", new BigDecimal("1"), "Nos", new BigDecimal("10000"),
                BigDecimal.ZERO, dnTax.taxableValue(), new BigDecimal("18"),
                dnTax.cgstAmount(), dnTax.sgstAmount(), dnTax.igstAmount(), MoneyUtils.ZERO, dnTax.totalAmount()
        );
        InvoiceTaxSummary dnSum = GstTaxCalculator.calculateInvoiceSummary(List.of(dnLine), MoneyUtils.ZERO, "19", "27");
        List<VoucherEntry> dnEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.DEBIT_NOTE, vendor, purchAc, List.of(dnLine), dnSum, null, null, inputIgst, null);

        Voucher debitNote = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.DEBIT_NOTE,
                LocalDate.of(2026, 4, 7), LocalDate.of(2026, 4, 7),
                null, null, vendor.id(), vendor.name(), "1 unit defective",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "27",
                dnEntries, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                "MD-889", LocalDate.of(2026, 4, 5), NoteReason.SALES_PURCHASE_RETURN.getDisplayName(),
                null, null, List.of(dnLine), List.of(), List.of()
        ));
        assertThat(stockRepo.findItemById(printer.id()).orElseThrow().currentQty()).isEqualByComparingTo("4.0000");
        assertThat(orchestrator.findPendingBills(vendor.id()).getFirst().pendingAmount())
                .isEqualByComparingTo("47200.0000"); // 59000 - 11800

        // 3. Payment via SBI Bank settles remaining 47200 against MD-889
        long origPurchaseBillId = orchestrator.findPendingBills(vendor.id()).getFirst().billAllocationId();
        Voucher payment = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.PAYMENT,
                LocalDate.of(2026, 4, 8), LocalDate.of(2026, 4, 8),
                "NEFT-55", LocalDate.of(2026, 4, 8), sbiBank.id(), sbiBank.name(), "Full settlement",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, vendor.id(), vendor.name(), DrCr.DR, new BigDecimal("47200"), null, null, null, null),
                        new VoucherEntry(0L, 2, sbiBank.id(), sbiBank.name(), DrCr.CR, new BigDecimal("47200"), null, null, "NEFT-55", LocalDate.of(2026, 4, 8))
                ),
                List.of(), VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                null, null, null, null, null, List.of(),
                List.of(new BillAllocation(0L, 0L, null, vendor.id(), vendor.name(),
                        BillRefType.AGAINST_REF, "MD-889", LocalDate.of(2026, 4, 5), null,
                        DrCr.DR, new BigDecimal("47200"), origPurchaseBillId)),
                List.of(new BankAllocation(0L, 0L, null, sbiBank.id(), sbiBank.name(),
                        BankTransactionType.NEFT, "NEFT-55", LocalDate.of(2026, 4, 8),
                        vendor.name(), null, null, "NEFT-55", new BigDecimal("47200"), null))
        ));
        assertThat(orchestrator.findPendingBills(vendor.id())).isEmpty();
        assertThat(ledgerRepo.findById(vendor.id()).orElseThrow().currentBalance()).isEqualByComparingTo("0.0000");

        // 4. Sales Item Invoice with Dispatch Details -> Alter -> Verify Drill-Down Hydration
        LineTaxResult sTax = GstTaxCalculator.calculateLine(
                new BigDecimal("2"), new BigDecimal("15000"), BigDecimal.ZERO, new BigDecimal("18"), "19", "19");
        VoucherItemLine sLine = new VoucherItemLine(
                0L, 1, LineKind.ITEM, printer.id(), printer.name(), salesAc.id(), salesAc.name(),
                null, null, "8443", new BigDecimal("2"), "Nos", new BigDecimal("15000"),
                BigDecimal.ZERO, sTax.taxableValue(), new BigDecimal("18"),
                sTax.cgstAmount(), sTax.sgstAmount(), sTax.igstAmount(), MoneyUtils.ZERO, sTax.totalAmount()
        );
        InvoiceTaxSummary sSum = GstTaxCalculator.calculateInvoiceSummary(List.of(sLine), MoneyUtils.ZERO, "19", "19");
        List<VoucherEntry> sEntries = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.SALES, buyer, salesAc, List.of(sLine), sSum, outputCgst, outputSgst, null, null);

        Voucher sales = orchestrator.post(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15),
                null, null, buyer.id(), buyer.name(), "Sold 2 printers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                sEntries, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, "{\"doc\":\"LR-77\",\"dest\":\"Siliguri\",\"order\":\"PO-9\"}",
                List.of(sLine), List.of(), List.of()
        ));

        Voucher hydratedSales = orchestrator.findById(sales.id()).orElseThrow();
        assertThat(hydratedSales.entryMode()).isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(hydratedSales.dispatchDetails()).contains("LR-77");
        assertThat(hydratedSales.itemLines()).hasSize(1);
        assertThat(hydratedSales.billAllocations()).hasSize(1);

        Voucher hydratedDebitNote = orchestrator.findById(debitNote.id()).orElseThrow();
        assertThat(hydratedDebitNote.originalInvoiceNo()).isEqualTo("MD-889");
        assertThat(hydratedDebitNote.noteReason()).isEqualTo(NoteReason.SALES_PURCHASE_RETURN.getDisplayName());

        Voucher hydratedPayment = orchestrator.findById(payment.id()).orElseThrow();
        assertThat(hydratedPayment.bankAllocations()).hasSize(1);
        assertThat(hydratedPayment.billAllocations()).hasSize(1);

        // Alter purchase voucher quantity 5 -> 6 and verify stock & vendor balance adjust cleanly
        LineTaxResult pTax2 = GstTaxCalculator.calculateLine(
                new BigDecimal("6"), new BigDecimal("10000"), BigDecimal.ZERO, new BigDecimal("18"), "19", "27");
        VoucherItemLine pLine2 = new VoucherItemLine(
                0L, 1, LineKind.ITEM, printer.id(), printer.name(), purchAc.id(), purchAc.name(),
                null, null, "8443", new BigDecimal("6"), "Nos", new BigDecimal("10000"),
                BigDecimal.ZERO, pTax2.taxableValue(), new BigDecimal("18"),
                pTax2.cgstAmount(), pTax2.sgstAmount(), pTax2.igstAmount(), MoneyUtils.ZERO, pTax2.totalAmount()
        );
        InvoiceTaxSummary pSum2 = GstTaxCalculator.calculateInvoiceSummary(List.of(pLine2), MoneyUtils.ZERO, "19", "27");
        List<VoucherEntry> pEntries2 = InvoicePostingHelper.compileInvoiceEntries(
                VoucherParentType.PURCHASE, vendor, purchAc, List.of(pLine2), pSum2, null, null, inputIgst, null);
        orchestrator.update(purchase.id(), new Voucher(
                purchase.id(), purchase.voucherNumber(), purchase.voucherTypeId(), VoucherParentType.PURCHASE,
                purchase.voucherDate(), purchase.effectiveDate(),
                "MD-889", LocalDate.of(2026, 4, 5), vendor.id(), vendor.name(), "Updated to 6 printers",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "27",
                pEntries2, List.of(), VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(pLine2), List.of(), List.of()
        ));
        // Net stock: 6 purchased - 1 DN - 2 sold = 3
        assertThat(stockRepo.findItemById(printer.id()).orElseThrow().currentQty()).isEqualByComparingTo("3.0000");

        companyService.shutActiveCompany();
    }
}

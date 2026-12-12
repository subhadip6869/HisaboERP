package app.vercel.originsd.hisaboerp.features.vouchers;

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
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.application.BillAllocationService;
import app.vercel.originsd.hisaboerp.features.vouchers.application.InventoryMovementMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator.ProjectedBalance;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankTransactionType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.NoteReason;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherStep1DomainAndPersistenceTest {

    @TempDir
    Path tempDir;

    @Test
    void calculatesProjectedBalanceAndInventoryManufacturingCosts() {
        ProjectedBalance p1 = AutoBalanceCalculator.calculateProjectedBalance(
                new BigDecimal("10000"), DrCr.DR, DrCr.CR, new BigDecimal("12500")
        );
        assertThat(p1.balance()).isEqualByComparingTo("2500.0000");
        assertThat(p1.side()).isEqualTo(DrCr.CR);

        BigDecimal unitCost = InventoryMovementMapper.computeEffectiveProductionRate(
                new BigDecimal("15000"), new BigDecimal("6")
        );
        assertThat(unitCost).isEqualByComparingTo("2500.0000");

        StockItem item = new StockItem(
                1L, "Widget", null, null, null, 1L, "Nos", "8471",
                GstTaxability.TAXABLE, new BigDecimal("18"), new BigDecimal("9"),
                new BigDecimal("9"), new BigDecimal("18"),
                new BigDecimal("5"), new BigDecimal("100"), new BigDecimal("500"),
                new BigDecimal("5"), new BigDecimal("500"), true
        );
        var check = InventoryMovementMapper.checkNegativeStock(item, new BigDecimal("8"));
        assertThat(check.negativeStock()).isTrue();
        assertThat(check.projectedQty()).isEqualByComparingTo("-3.0000");
    }

    @Test
    void postsSalesItemInvoiceWithAutoNewRefAndPartialReceiptSettlementAtomically() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Step1 ERP Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1)
        );

        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(tm),
                ledgerRepo, ledgerRepo, tm, session.getAuditLogService()
        );
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        InventoryMasterService invService = new InventoryMasterService(stockRepo, tm, session.getAuditLogService());

        AccountGroup debtors = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Sundry Debtors")).findFirst().orElseThrow();
        AccountGroup salesGrp = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Sales Accounts")).findFirst().orElseThrow();
        AccountGroup taxGrp = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Duties & Taxes")).findFirst().orElseThrow();
        AccountGroup bankGrp = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Bank Accounts")).findFirst().orElseThrow();

        Ledger customer = acct.createLedger("Apex Retail", debtors.id(), BigDecimal.ZERO, DrCr.DR, "19ABCDE1234F1Z5", "19");
        Ledger salesAc = acct.createLedger("Local Sales", salesGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger cgstAc = acct.createLedger("Output CGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger sgstAc = acct.createLedger("Output SGST", taxGrp.id(), BigDecimal.ZERO, DrCr.CR, null, "19");
        Ledger hdfc = acct.createLedger("HDFC Bank", bankGrp.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();

        UnitOfMeasure nos = invService.listUnits().stream().filter(u -> u.symbol().equals("Nos")).findFirst().orElseThrow();
        StockItem monitor = invService.createStockItem(
                "Monitor 24", null, nos.id(), "8528", GstTaxability.TAXABLE,
                new BigDecimal("18"), new BigDecimal("10"), new BigDecimal("8000")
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

        // 1. Post Sales Item Invoice -> 2 qty @ 10000 + 18% GST = 23600
        VoucherItemLine itemLine = new VoucherItemLine(
                0L, 1, VoucherItemLine.LineKind.ITEM, monitor.id(), monitor.name(),
                salesAc.id(), salesAc.name(), null, null, "8528",
                new BigDecimal("2"), "Nos", new BigDecimal("10000"), BigDecimal.ZERO,
                new BigDecimal("20000"), new BigDecimal("18"),
                new BigDecimal("1800"), new BigDecimal("1800"), BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("23600")
        );

        Voucher salesDraft = new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 15), LocalDate.of(2026, 4, 15),
                null, null, customer.id(), customer.name(), "Sold 2 monitors",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, customer.id(), customer.name(), DrCr.DR, new BigDecimal("23600"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesAc.id(), salesAc.name(), DrCr.CR, new BigDecimal("20000"), null, null, null, null),
                        new VoucherEntry(0L, 3, cgstAc.id(), cgstAc.name(), DrCr.CR, new BigDecimal("1800"), null, null, null, null),
                        new VoucherEntry(0L, 4, sgstAc.id(), sgstAc.name(), DrCr.CR, new BigDecimal("1800"), null, null, null, null)
                ),
                List.of(),
                VoucherTemplateMode.ITEM_INVOICE,
                null, null, null, null, null,
                List.of(itemLine), List.of(), List.of()
        );

        Voucher savedSales = orchestrator.post(salesDraft);
        assertThat(savedSales.entryMode()).isEqualTo(VoucherTemplateMode.ITEM_INVOICE);
        assertThat(savedSales.itemLines()).hasSize(1);
        assertThat(savedSales.inventoryEntries()).hasSize(1);
        assertThat(savedSales.billAllocations()).hasSize(1);
        assertThat(savedSales.billAllocations().getFirst().refType()).isEqualTo(BillRefType.NEW_REF);
        assertThat(savedSales.billAllocations().getFirst().billName()).isEqualTo("1");
        assertThat(stockRepo.findItemById(monitor.id()).orElseThrow().currentQty()).isEqualByComparingTo("8.0000");

        List<PendingBill> pendingBeforeReceipt = orchestrator.findPendingBills(customer.id());
        assertThat(pendingBeforeReceipt).hasSize(1);
        assertThat(pendingBeforeReceipt.getFirst().pendingAmount()).isEqualByComparingTo("23600.0000");

        // 2. Post partial Receipt via HDFC Bank with Bill Allocation + Bank Allocation
        BillAllocation receiptBill = new BillAllocation(
                0L, 0L, null, customer.id(), customer.name(),
                BillRefType.AGAINST_REF, "1", LocalDate.of(2026, 4, 15), null,
                DrCr.CR, new BigDecimal("10000"), pendingBeforeReceipt.getFirst().billAllocationId()
        );
        BankAllocation bankAlloc = new BankAllocation(
                0L, 0L, null, hdfc.id(), hdfc.name(),
                BankTransactionType.NEFT, "UTR-998877", LocalDate.of(2026, 4, 20),
                null, "HDFC", null, "UTR-998877", new BigDecimal("10000"), null
        );
        Voucher receiptDraft = new Voucher(
                0L, null, 0L, VoucherParentType.RECEIPT,
                LocalDate.of(2026, 4, 20), LocalDate.of(2026, 4, 20),
                "UTR-998877", LocalDate.of(2026, 4, 20), customer.id(), customer.name(), "Part payment",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, customer.id(), customer.name(), DrCr.CR, new BigDecimal("10000"), null, null, null, null),
                        new VoucherEntry(0L, 2, hdfc.id(), hdfc.name(), DrCr.DR, new BigDecimal("10000"), null, null, "UTR-998877", LocalDate.of(2026, 4, 20))
                ),
                List.of(),
                VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                null, null, null, null, null,
                List.of(), List.of(receiptBill), List.of(bankAlloc)
        );
        Voucher savedReceipt = orchestrator.post(receiptDraft);
        assertThat(savedReceipt.bankAllocations()).hasSize(1);

        List<PendingBill> pendingAfterReceipt = orchestrator.findPendingBills(customer.id());
        assertThat(pendingAfterReceipt).hasSize(1);
        assertThat(pendingAfterReceipt.getFirst().pendingAmount()).isEqualByComparingTo("13600.0000");

        // Cancelling the receipt restores full pending bill amount
        orchestrator.cancel(savedReceipt.id());
        assertThat(orchestrator.findPendingBills(customer.id()).getFirst().pendingAmount())
                .isEqualByComparingTo("23600.0000");

        // 3. Journal blocks Cash by default, allows when F12 toggled
        Voucher journalWithCash = new Voucher(
                0L, null, 0L, VoucherParentType.JOURNAL,
                LocalDate.of(2026, 4, 21), LocalDate.of(2026, 4, 21),
                null, null, null, null, "Cash adjustment",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("500"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesAc.id(), salesAc.name(), DrCr.CR, new BigDecimal("500"), null, null, null, null)
                ),
                List.of()
        );
        assertThatThrownBy(() -> orchestrator.post(journalWithCash))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("Allow Cash/Bank in Journal");

        configRepo.saveConfig(VoucherF12Config.defaults().withAllowCashBankInJournal(true));
        Voucher postedJournal = orchestrator.post(journalWithCash);
        assertThat(postedJournal.status()).isEqualTo(VoucherStatus.POSTED);

        // 4. Credit Note rejects missing Original Invoice metadata, accepts when provided
        Voucher invalidCn = new Voucher(
                0L, null, 0L, VoucherParentType.CREDIT_NOTE,
                LocalDate.of(2026, 4, 22), LocalDate.of(2026, 4, 22),
                null, null, customer.id(), customer.name(), "Missing orig ref",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, salesAc.id(), salesAc.name(), DrCr.DR, new BigDecimal("1000"), null, null, null, null),
                        new VoucherEntry(0L, 2, customer.id(), customer.name(), DrCr.CR, new BigDecimal("1000"), null, null, null, null)
                ),
                List.of()
        );
        assertThatThrownBy(() -> orchestrator.post(invalidCn))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("Original Invoice Number");

        Voucher validCn = new Voucher(
                0L, null, 0L, VoucherParentType.CREDIT_NOTE,
                LocalDate.of(2026, 4, 22), LocalDate.of(2026, 4, 22),
                null, null, customer.id(), customer.name(), "Sales Return",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, salesAc.id(), salesAc.name(), DrCr.DR, new BigDecimal("1000"), null, null, null, null),
                        new VoucherEntry(0L, 2, customer.id(), customer.name(), DrCr.CR, new BigDecimal("1000"), null, null, null, null)
                ),
                List.of(),
                VoucherTemplateMode.ACCOUNTING_INVOICE,
                "1", LocalDate.of(2026, 4, 15), NoteReason.SALES_PURCHASE_RETURN.getDisplayName(),
                null, null, List.of(), List.of(), List.of()
        );
        Voucher savedCn = orchestrator.post(validCn);
        assertThat(savedCn.originalInvoiceNo()).isEqualTo("1");
        assertThat(savedCn.billAllocations()).hasSize(1);
        assertThat(savedCn.billAllocations().getFirst().refType()).isEqualTo(BillRefType.AGAINST_REF);
        assertThat(orchestrator.findPendingBills(customer.id()).getFirst().pendingAmount())
                .isEqualByComparingTo("22600.0000");

        companyService.shutActiveCompany();
    }
}

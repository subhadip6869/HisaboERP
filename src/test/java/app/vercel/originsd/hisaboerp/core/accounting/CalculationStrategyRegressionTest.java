package app.vercel.originsd.hisaboerp.core.accounting;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.DraftLedgerLine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.LedgerProjection;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.StockProjection;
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
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillRefType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.PendingBill;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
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
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class CalculationStrategyRegressionTest {

    @TempDir
    Path tempDir;

    private record Env(
            ActiveCompanySession session,
            AccountMasterService acct,
            InventoryMasterService inv,
            SqliteLedgerRepository ledgerRepo,
            SqliteStockItemRepository stockRepo,
            SqliteVoucherRepository voucherRepo,
            VoucherService voucherService,
            VoucherPostingOrchestrator orchestrator,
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
        VoucherPostingOrchestrator orch = new VoucherPostingOrchestrator(vs, new BillAllocationService(voucherRepo));
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));
        return new Env(session, acct, inv, ledgerRepo, stockRepo, voucherRepo, vs, orch, groups);
    }

    @Test
    void alterContraWithoutAmountChangeProducesExactSavedBalanceAndUpdatesAccuratelyOnAmountEdit() {
        Env env = bootstrap("Alter Contra Co");
        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        // Set Cash opening = 5,00,000.00 Dr
        cash = env.acct().updateLedger(cash.id(), new AccountMasterService.LedgerSaveRequest(
                cash.name(), null, cash.groupId(),
                new BigDecimal("500000.00"), DrCr.DR,
                null, null, null, null, null, null, null, null,
                false, 0, BigDecimal.ZERO, null, null, null, null, null,
                null, null, BigDecimal.ZERO, false, null, false));
        Ledger sbi = env.acct().createLedger("SBI Bank", env.groups().get("Bank Accounts").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");

        // Post Contra #1: Cash Dr 25,000.00, SBI Cr 25,000.00 -> Cash = 5,25,000 Dr, SBI = 25,000 Cr
        Voucher contra1 = env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 2),
                null, null, null, null, "Cash withdrawal",
                new BigDecimal("25000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("25000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, sbi.id(), sbi.name(), DrCr.CR, new BigDecimal("25000.00"), null, null, null, null)
                ),
                List.of()
        ));

        Ledger cashSaved = env.ledgerRepo().findById(cash.id()).orElseThrow();
        Ledger sbiSaved = env.ledgerRepo().findById(sbi.id()).orElseThrow();
        assertThat(cashSaved.currentBalance()).isEqualByComparingTo("525000.0000");
        assertThat(cashSaved.currentBalanceType()).isEqualTo(DrCr.DR);
        assertThat(sbiSaved.currentBalance()).isEqualByComparingTo("25000.0000");
        assertThat(sbiSaved.currentBalanceType()).isEqualTo(DrCr.CR);

        // 1. Open Alter Contra #1 WITHOUT changing amount: ProjectedClosing == SavedCurBal (no double-counting!)
        SignedAmount cashSavedSigned = SignedAmount.of(cashSaved.currentBalance(), cashSaved.currentBalanceType());
        SignedAmount cashBaseSigned = env.ledgerRepo().getLedgerBalance(cash.id(), null, contra1.id());
        SignedAmount sbiSavedSigned = SignedAmount.of(sbiSaved.currentBalance(), sbiSaved.currentBalanceType());
        SignedAmount sbiBaseSigned = env.ledgerRepo().getLedgerBalance(sbi.id(), null, contra1.id());

        List<DraftLedgerLine> unchangedDraft = List.of(
                new DraftLedgerLine(cash.id(), DrCr.DR, new BigDecimal("25000.00")),
                new DraftLedgerLine(sbi.id(), DrCr.CR, new BigDecimal("25000.00"))
        );
        LedgerProjection cashProjUnchanged = BalanceProjectionEngine.projectLedger(
                cashSavedSigned, cashBaseSigned, unchangedDraft, cash.id());
        LedgerProjection sbiProjUnchanged = BalanceProjectionEngine.projectLedger(
                sbiSavedSigned, sbiBaseSigned, unchangedDraft, sbi.id());

        assertThat(cashProjUnchanged.projectedClosing()).isEqualTo(cashSavedSigned);
        assertThat(sbiProjUnchanged.projectedClosing()).isEqualTo(sbiSavedSigned);
        assertThat(BalanceProjectionEngine.formatLedgerBalanceHint(cashProjUnchanged, true))
                .contains("Cur Bal (Saved): ₹ 5,25,000.00 Dr")
                .contains("After Update: ₹ 5,25,000.00 Dr");

        // 2. Increase amount to 30,000.00 in preview and DB commit
        List<DraftLedgerLine> increasedDraft = List.of(
                new DraftLedgerLine(cash.id(), DrCr.DR, new BigDecimal("30000.00")),
                new DraftLedgerLine(sbi.id(), DrCr.CR, new BigDecimal("30000.00"))
        );
        LedgerProjection cashProjInc = BalanceProjectionEngine.projectLedger(
                cashSavedSigned, cashBaseSigned, increasedDraft, cash.id());
        LedgerProjection sbiProjInc = BalanceProjectionEngine.projectLedger(
                sbiSavedSigned, sbiBaseSigned, increasedDraft, sbi.id());
        assertThat(cashProjInc.projectedClosing()).isEqualTo(SignedAmount.debit(new BigDecimal("530000.00")));
        assertThat(sbiProjInc.projectedClosing()).isEqualTo(SignedAmount.credit(new BigDecimal("30000.00")));

        env.voucherService().updateVoucher(contra1.id(), new Voucher(
                contra1.id(), contra1.voucherNumber(), contra1.voucherTypeId(), VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 2),
                null, null, null, null, "Updated withdrawal",
                new BigDecimal("30000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("30000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, sbi.id(), sbi.name(), DrCr.CR, new BigDecimal("30000.00"), null, null, null, null)
                ),
                List.of()
        ));
        assertThat(env.ledgerRepo().findById(cash.id()).orElseThrow().currentBalance()).isEqualByComparingTo("530000.0000");
        assertThat(env.ledgerRepo().findById(sbi.id()).orElseThrow().currentBalance()).isEqualByComparingTo("30000.0000");

        // Decrease amount to 10,000.00 -> Cash = 5,10,000 Dr, SBI = 10,000 Cr
        env.voucherService().updateVoucher(contra1.id(), new Voucher(
                contra1.id(), contra1.voucherNumber(), contra1.voucherTypeId(), VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 2),
                null, null, null, null, "Reduced withdrawal",
                new BigDecimal("10000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("10000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, sbi.id(), sbi.name(), DrCr.CR, new BigDecimal("10000.00"), null, null, null, null)
                ),
                List.of()
        ));
        assertThat(env.ledgerRepo().findById(cash.id()).orElseThrow().currentBalance()).isEqualByComparingTo("510000.0000");
        assertThat(env.ledgerRepo().findById(sbi.id()).orElseThrow().currentBalance()).isEqualByComparingTo("10000.0000");
    }

    @Test
    void swappingLedgerDuringEditReversesOldLedgerAndAppliesNewLedgerAtomically() {
        Env env = bootstrap("Swap Ledger Co");
        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger sbi = env.acct().createLedger("SBI Bank", env.groups().get("Bank Accounts").id(),
                new BigDecimal("50000.00"), DrCr.DR, null, "19");
        Ledger hdfc = env.acct().createLedger("HDFC Bank", env.groups().get("Bank Accounts").id(),
                new BigDecimal("40000.00"), DrCr.DR, null, "19");

        Voucher contra = env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 3), LocalDate.of(2026, 4, 3),
                null, null, null, null, "Bank transfer",
                new BigDecimal("15000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("15000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, sbi.id(), sbi.name(), DrCr.CR, new BigDecimal("15000.00"), null, null, null, null)
                ),
                List.of()
        ));
        assertThat(env.ledgerRepo().findById(sbi.id()).orElseThrow().currentBalance()).isEqualByComparingTo("35000.0000");

        // Swap SBI Bank -> HDFC Bank
        env.voucherService().updateVoucher(contra.id(), new Voucher(
                contra.id(), contra.voucherNumber(), contra.voucherTypeId(), VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 3), LocalDate.of(2026, 4, 3),
                null, null, null, null, "Swapped to HDFC",
                new BigDecimal("15000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("15000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, hdfc.id(), hdfc.name(), DrCr.CR, new BigDecimal("15000.00"), null, null, null, null)
                ),
                List.of()
        ));

        // SBI fully restored to 50,000.00 Dr; HDFC reduced to 25,000.00 Dr
        Ledger sbiAfter = env.ledgerRepo().findById(sbi.id()).orElseThrow();
        Ledger hdfcAfter = env.ledgerRepo().findById(hdfc.id()).orElseThrow();
        assertThat(sbiAfter.currentBalance()).isEqualByComparingTo("50000.0000");
        assertThat(sbiAfter.currentBalanceType()).isEqualTo(DrCr.DR);
        assertThat(hdfcAfter.currentBalance()).isEqualByComparingTo("25000.0000");
        assertThat(hdfcAfter.currentBalanceType()).isEqualTo(DrCr.DR);
    }

    @Test
    void cancellingVoucherResetsLedgerBalancesAndStockQuantitiesToExactPreVoucherValues() {
        Env env = bootstrap("Cancel Voucher Co");
        UnitOfMeasure pcs = env.inv().listUnits().getFirst();
        StockItem item = env.inv().createStockItem(
                "Wireless Mouse", null, pcs.id(), "8471",
                GstTaxability.TAXABLE, new BigDecimal("18"),
                new BigDecimal("50"), new BigDecimal("500.00"));
        Ledger customer = env.acct().createLedger("Metro Buyer", env.groups().get("Sundry Debtors").id(),
                new BigDecimal("1000.00"), DrCr.DR, null, "19");
        Ledger salesAc = env.acct().createLedger("Local Sales", env.groups().get("Sales Accounts").id(),
                BigDecimal.ZERO, DrCr.CR, null, "19");

        Voucher sale = env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 4), LocalDate.of(2026, 4, 4),
                null, null, customer.id(), customer.name(), "Sale #1",
                new BigDecimal("5000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, customer.id(), customer.name(), DrCr.DR, new BigDecimal("5000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesAc.id(), salesAc.name(), DrCr.CR, new BigDecimal("5000.00"), null, null, null, null)
                ),
                List.of(
                        new VoucherInventoryEntry(0L, 1, item.id(), item.name(), null,
                                VoucherInventoryEntry.MovementType.OUT, new BigDecimal("10"),
                                new BigDecimal("500.00"), BigDecimal.ZERO, new BigDecimal("5000.00"),
                                "8471", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                )
        ));

        assertThat(env.ledgerRepo().findById(customer.id()).orElseThrow().currentBalance()).isEqualByComparingTo("6000.0000");
        assertThat(env.stockRepo().findItemById(item.id()).orElseThrow().currentQty()).isEqualByComparingTo("40.0000");

        env.voucherService().cancelVoucher(sale.id());

        assertThat(env.ledgerRepo().findById(customer.id()).orElseThrow().currentBalance()).isEqualByComparingTo("1000.0000");
        assertThat(env.ledgerRepo().findById(salesAc.id()).orElseThrow().currentBalance()).isEqualByComparingTo("0.0000");
        assertThat(env.stockRepo().findItemById(item.id()).orElseThrow().currentQty()).isEqualByComparingTo("50.0000");
        assertThat(env.stockRepo().findItemById(item.id()).orElseThrow().currentValue()).isEqualByComparingTo("25000.0000");
    }

    @Test
    void balanceCrossingZeroInBothDirectionsPreservesExactSignedArithmeticAndMultiLineAggregation() {
        // Debit -> Credit (Bank 10,000 Dr minus 25,000 Cr = 15,000 Cr)
        SignedAmount bankStart = SignedAmount.debit(new BigDecimal("10000.00"));
        LedgerProjection crossedToCr = BalanceProjectionEngine.projectLedger(
                bankStart, bankStart,
                List.of(
                        new DraftLedgerLine(7L, DrCr.CR, new BigDecimal("15000.00")),
                        new DraftLedgerLine(7L, DrCr.CR, new BigDecimal("10000.00"))
                ),
                7L
        );
        assertThat(crossedToCr.projectedClosing().side()).isEqualTo(DrCr.CR);
        assertThat(crossedToCr.projectedClosing().magnitude()).isEqualByComparingTo("15000.0000");
        assertThat(crossedToCr.projectedClosing().formatWithDrCrOrZero()).isEqualTo("15,000.00 Cr");

        // Credit -> Debit (15,000 Cr plus 20,000 Dr = 5,000 Dr)
        LedgerProjection crossedBackToDr = BalanceProjectionEngine.projectLedger(
                crossedToCr.projectedClosing(), crossedToCr.projectedClosing(),
                List.of(new DraftLedgerLine(7L, DrCr.DR, new BigDecimal("20000.00"))),
                7L
        );
        assertThat(crossedBackToDr.projectedClosing().side()).isEqualTo(DrCr.DR);
        assertThat(crossedBackToDr.projectedClosing().magnitude()).isEqualByComparingTo("5000.0000");
        assertThat(crossedBackToDr.projectedClosing().formatWithDrCrOrZero()).isEqualTo("5,000.00 Dr");
    }

    @Test
    void editingSalesInvoiceDoesNotDoubleDeductStockInAvailabilityCheck() {
        Env env = bootstrap("Stock Edit Co");
        UnitOfMeasure pcs = env.inv().listUnits().getFirst();
        // Opening = 12 units
        StockItem item = env.inv().createStockItem(
                "Router", null, pcs.id(), "8517",
                GstTaxability.TAXABLE, new BigDecimal("18"),
                new BigDecimal("12"), new BigDecimal("1000.00"));
        Ledger buyer = env.acct().createLedger("Alpha Buyer", env.groups().get("Sundry Debtors").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger salesAc = env.acct().createLedger("Sales", env.groups().get("Sales Accounts").id(),
                BigDecimal.ZERO, DrCr.CR, null, "19");

        // Sell 10 units -> remaining DB stock = 2 units
        Voucher sale = env.voucherService().postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 6), LocalDate.of(2026, 4, 6),
                null, null, buyer.id(), buyer.name(), "Sale 10",
                new BigDecimal("10000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, buyer.id(), buyer.name(), DrCr.DR, new BigDecimal("10000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesAc.id(), salesAc.name(), DrCr.CR, new BigDecimal("10000.00"), null, null, null, null)
                ),
                List.of(
                        new VoucherInventoryEntry(0L, 1, item.id(), item.name(), null,
                                VoucherInventoryEntry.MovementType.OUT, new BigDecimal("10"),
                                new BigDecimal("1000.00"), BigDecimal.ZERO, new BigDecimal("10000.00"),
                                "8517", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                )
        ));

        // When editing this Sales Invoice, excluding sale.id() restores baseline = 12 units (not 2!)
        BigDecimal baseAvail = env.stockRepo().getAvailableStock(item.id(), null, null, sale.id());
        assertThat(baseAvail).isEqualByComparingTo("12.0000");

        StockProjection editCheck = BalanceProjectionEngine.projectStock(
                baseAvail, new BigDecimal("10"), BigDecimal.ZERO);
        assertThat(editCheck.negativeStock()).isFalse();
        assertThat(editCheck.projectedQty()).isEqualByComparingTo("2.0000");

        // Exceeding 12 units (e.g. 15 units) correctly detects -3 negative stock
        StockProjection overCheck = BalanceProjectionEngine.projectStock(
                baseAvail, new BigDecimal("15"), BigDecimal.ZERO);
        assertThat(overCheck.negativeStock()).isTrue();
        assertThat(overCheck.projectedQty()).isEqualByComparingTo("-3.0000");
    }

    @Test
    void editingReceiptWithBillByBillShowsExactPreEditPendingInvoiceBalance() {
        Env env = bootstrap("Bill Edit Co");
        Ledger cash = env.ledgerRepo().findByName("Cash").orElseThrow();
        Ledger customer = env.acct().createLedger("Beta Customer", env.groups().get("Sundry Debtors").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger salesAc = env.acct().createLedger("Sales", env.groups().get("Sales Accounts").id(),
                BigDecimal.ZERO, DrCr.CR, null, "19");

        // 1. Sales Invoice #1 for 10,000.00 (auto-creates NEW_REF bill)
        Voucher invoice = env.orchestrator().post(new Voucher(
                0L, null, 0L, VoucherParentType.SALES,
                LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1),
                null, null, customer.id(), customer.name(), "Inv 1",
                new BigDecimal("10000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, customer.id(), customer.name(), DrCr.DR, new BigDecimal("10000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, salesAc.id(), salesAc.name(), DrCr.CR, new BigDecimal("10000.00"), null, null, null, null)
                ),
                List.of(), VoucherTemplateMode.ACCOUNTING_INVOICE,
                null, null, null, null, null,
                List.of(new VoucherItemLine(0L, 1, VoucherItemLine.LineKind.SERVICE, null, null,
                        salesAc.id(), salesAc.name(), null, null, "9983", BigDecimal.ONE, "Nos",
                        new BigDecimal("10000.00"), BigDecimal.ZERO, new BigDecimal("10000.00"),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        new BigDecimal("10000.00"))),
                List.of(), List.of()
        ));

        List<PendingBill> beforeReceipt = env.orchestrator().findPendingBills(customer.id(), null);
        assertThat(beforeReceipt).hasSize(1);
        PendingBill invBill = beforeReceipt.getFirst();
        assertThat(invBill.pendingAmount()).isEqualByComparingTo("10000.0000");

        // 2. Post Receipt #1 settling 6,000.00 against Inv 1 -> remaining pending becomes 4,000.00
        Voucher receipt = env.orchestrator().post(new Voucher(
                0L, null, 0L, VoucherParentType.RECEIPT,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, customer.id(), customer.name(), "Part receipt",
                new BigDecimal("6000.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.DR, new BigDecimal("6000.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, customer.id(), customer.name(), DrCr.CR, new BigDecimal("6000.00"), null, null, null, null)
                ),
                List.of(), VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY,
                null, null, null, null, null, List.of(),
                List.of(new BillAllocation(0L, 0L, null, customer.id(), customer.name(),
                        BillRefType.AGAINST_REF, invBill.billName(), invoice.voucherDate(), null,
                        DrCr.CR, new BigDecimal("6000.00"), invBill.billAllocationId())),
                List.of()
        ));

        // Normal pending query shows 4,000.00
        assertThat(env.orchestrator().findPendingBills(customer.id()).getFirst().pendingAmount())
                .isEqualByComparingTo("4000.0000");

        // Edit-mode query excluding receipt.id() restores exact pre-settlement pending = 10,000.00!
        List<PendingBill> editPending = env.orchestrator().findPendingBills(customer.id(), receipt.id());
        assertThat(editPending).hasSize(1);
        assertThat(editPending.getFirst().pendingAmount()).isEqualByComparingTo("10000.0000");
    }
}

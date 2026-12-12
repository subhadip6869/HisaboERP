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
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper.SingleEntryDraft;
import app.vercel.originsd.hisaboerp.features.vouchers.application.SingleEntryToDoubleEntryMapper.SingleEntryLine;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator.AutoBalanceState;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.AutoBalanceCalculator.BalanceLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherBehaviorProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntryMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTypeRuleRegistry;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherEngineAndMapperTest {

    @TempDir
    Path tempDir;

    private final VoucherTypeRuleRegistry registry = VoucherTypeRuleRegistry.createDefault();

    @Test
    void singleEntryReceiptPaymentAndContraExpandIntoBalancedDoubleEntry() {
        // Receipt: Header Cash (DR) = 5000 + 3000 = 8000; Customer A (CR 5000), Customer B (CR 3000)
        VoucherBehaviorProfile receipt = registry.getProfile(VoucherParentType.RECEIPT);
        assertThat(receipt.defaultEntryMode()).isEqualTo(VoucherEntryMode.SINGLE_ENTRY);
        assertThat(receipt.doubleEntryStartingSide()).isEqualTo(DrCr.CR);

        List<VoucherEntry> receiptEntries = SingleEntryToDoubleEntryMapper.expand(
                receipt, 1L, "Cash",
                List.of(
                        new SingleEntryLine(10L, "Customer A", new BigDecimal("5000")),
                        new SingleEntryLine(11L, "Customer B", new BigDecimal("3000"))
                )
        );
        assertThat(receiptEntries).hasSize(3);
        assertThat(receiptEntries.get(0).entryType()).isEqualTo(DrCr.CR);
        assertThat(receiptEntries.get(1).entryType()).isEqualTo(DrCr.CR);
        assertThat(receiptEntries.get(2).entryType()).isEqualTo(DrCr.DR);
        assertThat(receiptEntries.get(2).ledgerName()).isEqualTo("Cash");
        assertThat(receiptEntries.get(2).amount()).isEqualByComparingTo("8000.0000");

        // Payment: Header Bank (CR) = 2500.75; Rent (DR 2500.75)
        VoucherBehaviorProfile payment = registry.getProfile(VoucherParentType.PAYMENT);
        assertThat(payment.defaultEntryMode()).isEqualTo(VoucherEntryMode.SINGLE_ENTRY);
        assertThat(payment.doubleEntryStartingSide()).isEqualTo(DrCr.DR);

        List<VoucherEntry> paymentEntries = SingleEntryToDoubleEntryMapper.expand(
                payment, 2L, "HDFC Bank",
                List.of(new SingleEntryLine(12L, "Office Rent", new BigDecimal("2500.75")))
        );
        assertThat(paymentEntries).hasSize(2);
        assertThat(paymentEntries.get(0).entryType()).isEqualTo(DrCr.DR);
        assertThat(paymentEntries.get(1).entryType()).isEqualTo(DrCr.CR);
        assertThat(paymentEntries.get(1).amount()).isEqualByComparingTo("2500.7500");

        // Contra: Header HDFC Bank (DR) = 15000; Source Cash (CR 15000)
        VoucherBehaviorProfile contra = registry.getProfile(VoucherParentType.CONTRA);
        assertThat(contra.defaultEntryMode()).isEqualTo(VoucherEntryMode.SINGLE_ENTRY);
        assertThat(contra.doubleEntryStartingSide()).isEqualTo(DrCr.CR);

        List<VoucherEntry> contraEntries = SingleEntryToDoubleEntryMapper.expand(
                contra, 2L, "HDFC Bank",
                List.of(new SingleEntryLine(1L, "Cash", new BigDecimal("15000")))
        );
        assertThat(contraEntries).hasSize(2);
        assertThat(contraEntries.get(0).entryType()).isEqualTo(DrCr.CR);
        assertThat(contraEntries.get(1).entryType()).isEqualTo(DrCr.DR);
        assertThat(contraEntries.get(1).amount()).isEqualByComparingTo("15000.0000");
    }

    @Test
    void multiLineSplitAutoBalancesRemainingBigDecimalDifference() {
        // Row 1: Cr 10000 -> Next row should be Dr 10000
        List<BalanceLine> step1 = List.of(BalanceLine.locked(DrCr.CR, new BigDecimal("10000")));
        AutoBalanceState s1 = AutoBalanceCalculator.calculateState(step1, DrCr.CR);
        assertThat(s1.balanced()).isFalse();
        assertThat(s1.nextRowSide()).isEqualTo(DrCr.DR);
        assertThat(s1.remainingDifference()).isEqualByComparingTo("10000.0000");

        // User edits Row 2 from 10000 to partial 6000 (split) -> Row 3 should auto-fill Dr 4000
        List<BalanceLine> step2 = List.of(
                BalanceLine.locked(DrCr.CR, new BigDecimal("10000")),
                BalanceLine.locked(DrCr.DR, new BigDecimal("6000.25"))
        );
        AutoBalanceState s2 = AutoBalanceCalculator.calculateState(step2, DrCr.CR);
        assertThat(s2.balanced()).isFalse();
        assertThat(s2.nextRowSide()).isEqualTo(DrCr.DR);
        assertThat(s2.remainingDifference()).isEqualByComparingTo("3999.7500");

        // Row 3 takes remaining 3999.75 -> Balanced
        List<BalanceLine> step3 = List.of(
                BalanceLine.locked(DrCr.CR, new BigDecimal("10000")),
                BalanceLine.locked(DrCr.DR, new BigDecimal("6000.25")),
                BalanceLine.unlocked(s2.nextRowSide(), s2.remainingDifference())
        );
        AutoBalanceState s3 = AutoBalanceCalculator.calculateState(step3, DrCr.CR);
        assertThat(s3.balanced()).isTrue();
        assertThat(s3.hasPositiveTotal()).isTrue();
        assertThat(s3.remainingDifference()).isEqualByComparingTo("0.0000");
    }

    @Test
    void editingEarlierRowDynamicallyRecalculatesUnlockedTrailingRow() {
        List<BalanceLine> lines = List.of(
                BalanceLine.locked(DrCr.CR, new BigDecimal("12500.50")),
                BalanceLine.locked(DrCr.DR, new BigDecimal("6000.00")),
                BalanceLine.unlocked(DrCr.DR, new BigDecimal("4000.00"))
        );

        List<BalanceLine> recalculated = AutoBalanceCalculator.recalculateAfterEdit(lines, 0, DrCr.CR);
        assertThat(recalculated.get(2).side()).isEqualTo(DrCr.DR);
        assertThat(recalculated.get(2).amount()).isEqualByComparingTo("6500.5000");
        assertThat(AutoBalanceCalculator.calculateState(recalculated, DrCr.CR).balanced()).isTrue();

        // Manually locked final row must not be overwritten
        List<BalanceLine> lockedLines = List.of(
                BalanceLine.locked(DrCr.CR, new BigDecimal("12500.50")),
                BalanceLine.locked(DrCr.DR, new BigDecimal("6000.00")),
                BalanceLine.locked(DrCr.DR, new BigDecimal("4000.00"))
        );
        List<BalanceLine> untouched = AutoBalanceCalculator.recalculateAfterEdit(lockedLines, 0, DrCr.CR);
        assertThat(untouched.get(2).amount()).isEqualByComparingTo("4000.0000");
    }

    @Test
    void rejectsZeroOrUnbalancedAndPersistsExpandedSingleEntryAtomically() {
        VoucherBehaviorProfile receipt = registry.getProfile(VoucherParentType.RECEIPT);

        // Zero amount line rejected
        assertThatThrownBy(() -> SingleEntryToDoubleEntryMapper.expand(
                receipt, 1L, "Cash",
                List.of(new SingleEntryLine(10L, "Customer A", BigDecimal.ZERO))
        )).isInstanceOf(AccountingValidationException.class);

        // Empty lines rejected
        assertThatThrownBy(() -> SingleEntryToDoubleEntryMapper.expand(
                receipt, 1L, "Cash", List.of()
        )).isInstanceOf(AccountingValidationException.class);

        // Same ledger as Header and Line rejected
        assertThatThrownBy(() -> SingleEntryToDoubleEntryMapper.expand(
                receipt, 1L, "Cash",
                List.of(new SingleEntryLine(1L, "Cash", new BigDecimal("500")))
        )).isInstanceOf(AccountingValidationException.class);

        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);
        config.setVoucherSideLabelStyle(SideLabelStyle.BY_TO);
        config.setVoucherEntryMode(VoucherParentType.PAYMENT, VoucherEntryMode.DOUBLE_ENTRY);
        assertThat(config.getVoucherSideLabelStyle()).isEqualTo(SideLabelStyle.BY_TO);
        assertThat(config.getVoucherEntryMode(VoucherParentType.PAYMENT, VoucherEntryMode.SINGLE_ENTRY))
                .isEqualTo(VoucherEntryMode.DOUBLE_ENTRY);

        CompanyService companyService = new CompanyService(
                config, new SqliteCompanyRepository(), new DefaultCompanySeeder(), new EventBus());
        ActiveCompanySession session = companyService.createCompany(
                "UX Test Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1));

        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo, ledgerRepo, session.getTransactionManager(), session.getAuditLogService());
        AccountGroup debtors = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Sundry Debtors")).findFirst().orElseThrow();
        Ledger custA = acct.createLedger("Customer A", debtors.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger custB = acct.createLedger("Customer B", debtors.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();

        SqliteVoucherRepository vchRepo = new SqliteVoucherRepository(session.getTransactionManager());
        VoucherService voucherService = new VoucherService(
                vchRepo, vchRepo, ledgerRepo, ledgerRepo,
                new SqliteStockItemRepository(session.getTransactionManager()),
                VoucherService.defaultStrategyRegistry(ledgerRepo),
                session.getTransactionManager(), session.getAuditLogService());

        List<VoucherEntry> expanded = SingleEntryToDoubleEntryMapper.expand(
                receipt, cash.id(), cash.name(),
                List.of(
                        new SingleEntryLine(custA.id(), custA.name(), new BigDecimal("5000")),
                        new SingleEntryLine(custB.id(), custB.name(), new BigDecimal("3000"))
                )
        );
        Voucher posted = voucherService.postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.RECEIPT,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                null, null, cash.id(), cash.name(), "Multi-customer receipt",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                expanded, List.of()
        ));

        assertThat(ledgerRepo.findById(cash.id()).orElseThrow().currentBalance()).isEqualByComparingTo("8000.0000");
        assertThat(ledgerRepo.findById(custA.id()).orElseThrow().currentBalance()).isEqualByComparingTo("5000.0000");
        assertThat(ledgerRepo.findById(custB.id()).orElseThrow().currentBalance()).isEqualByComparingTo("3000.0000");

        // Clean editing detection restores Single-Entry draft cleanly
        Optional<SingleEntryDraft> extracted = SingleEntryToDoubleEntryMapper.tryExtractSingleEntryDraft(posted, receipt);
        assertThat(extracted).isPresent();
        assertThat(extracted.get().headerLedgerId()).isEqualTo(cash.id());
        assertThat(extracted.get().lines()).hasSize(2);

        // Unbalanced double-entry voucher is rejected before DB commit
        Voucher unbalanced = new Voucher(
                0L, null, 0L, VoucherParentType.JOURNAL,
                LocalDate.of(2026, 4, 11), LocalDate.of(2026, 4, 11),
                null, null, null, null, "Bad journal",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, custA.id(), custA.name(), DrCr.DR, new BigDecimal("500"), null, null, null, null),
                        new VoucherEntry(0L, 2, custB.id(), custB.name(), DrCr.CR, new BigDecimal("499"), null, null, null, null)
                ),
                List.of()
        );
        assertThatThrownBy(() -> voucherService.postVoucher(unbalanced))
                .isInstanceOf(AccountingValidationException.class);
    }

    @Test
    void ruleRegistryPrioritizesCashBankAndPartyLedgersFirst() {
        Ledger debtor = new Ledger(1, "Acme Corp", null, 1, "Sundry Debtors",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, false, true);
        Ledger cash = new Ledger(2, "Cash", null, 2, "Cash-in-Hand",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, true, true);
        Ledger expense = new Ledger(3, "Office Rent", null, 3, "Indirect Expenses",
                BigDecimal.ZERO, DrCr.DR, BigDecimal.ZERO, DrCr.DR, null, "19", null, null,
                BigDecimal.ZERO, 0, null, null, null, false, true);

        VoucherBehaviorProfile payment = registry.getProfile(VoucherParentType.PAYMENT);
        List<Ledger> prioritizedHeader = VoucherTypeRuleRegistry.filterAndPrioritize(
                List.of(debtor, expense, cash),
                payment.strictlyAllowedGroups(),
                payment.prioritizedHeaderGroups()
        );
        assertThat(prioritizedHeader.getFirst().name()).isEqualTo("Cash");

        VoucherBehaviorProfile contra = registry.getProfile(VoucherParentType.CONTRA);
        List<Ledger> contraOnly = VoucherTypeRuleRegistry.filterAndPrioritize(
                List.of(debtor, expense, cash),
                contra.strictlyAllowedGroups(),
                contra.prioritizedHeaderGroups()
        );
        assertThat(contraOnly).containsExactly(cash);
    }
}

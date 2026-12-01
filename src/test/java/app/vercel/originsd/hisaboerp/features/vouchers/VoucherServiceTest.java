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
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void postsDuplicatesAndCancelsVouchersWithAtomicBalanceUpdates() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "Voucher Test Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1)
        );

        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService accountService = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo,
                ledgerRepo,
                session.getTransactionManager(),
                session.getAuditLogService()
        );

        AccountGroup expenseGroup = accountService.listAllGroups().stream()
                .filter(g -> g.name().equals("Indirect Expenses"))
                .findFirst().orElseThrow();

        Ledger rent = accountService.createLedger("Office Rent", expenseGroup.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger cash = ledgerRepo.findByName("Cash").orElseThrow();

        SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(session.getTransactionManager());
        VoucherService voucherService = new VoucherService(
                voucherRepo,
                voucherRepo,
                ledgerRepo,
                ledgerRepo,
                new SqliteStockItemRepository(session.getTransactionManager()),
                VoucherService.defaultStrategyRegistry(ledgerRepo),
                session.getTransactionManager(),
                session.getAuditLogService()
        );

        // 1. Unbalanced voucher is rejected
        Voucher unbalanced = new Voucher(
                0L, null, 0L, VoucherParentType.PAYMENT,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, null, null, "Unbalanced test",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rent.id(), rent.name(), DrCr.DR, new BigDecimal("5000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("4999"), null, null, null, null)
                ),
                List.of()
        );
        assertThatThrownBy(() -> voucherService.postVoucher(unbalanced))
                .isInstanceOf(AccountingValidationException.class);

        // 2. Balanced payment voucher posts & updates ledger balances
        Voucher payment = new Voucher(
                0L, null, 0L, VoucherParentType.PAYMENT,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, null, null, "April Rent",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rent.id(), rent.name(), DrCr.DR, new BigDecimal("5000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("5000"), null, null, null, null)
                ),
                List.of()
        );
        Voucher saved = voucherService.postVoucher(payment);
        assertThat(saved.voucherNumber()).isEqualTo("1");
        assertThat(ledgerRepo.findById(rent.id()).orElseThrow().currentBalance()).isEqualByComparingTo("5000.0000");
        assertThat(ledgerRepo.findById(cash.id()).orElseThrow().currentBalanceType()).isEqualTo(DrCr.CR);

        // 3. Duplicate voucher (Alt+2) gets new voucher number
        Voucher dup = voucherService.duplicateVoucher(saved.id(), LocalDate.of(2026, 5, 5));
        assertThat(dup.voucherNumber()).isEqualTo("2");
        assertThat(ledgerRepo.findById(rent.id()).orElseThrow().currentBalance()).isEqualByComparingTo("10000.0000");

        // 3b. Alter duplicated voucher: change amount from 5000 -> 7500
        Voucher altered = voucherService.updateVoucher(dup.id(), new Voucher(
                dup.id(), dup.voucherNumber(), dup.voucherTypeId(), dup.voucherTypeCode(),
                LocalDate.of(2026, 5, 6), LocalDate.of(2026, 5, 6),
                "REF-7500", null, null, null, "Updated May Rent",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rent.id(), rent.name(), DrCr.DR, new BigDecimal("7500"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("7500"), null, null, null, null)
                ),
                List.of()
        ));
        assertThat(altered.totalAmount()).isEqualByComparingTo("7500.0000");
        assertThat(ledgerRepo.findById(rent.id()).orElseThrow().currentBalance()).isEqualByComparingTo("12500.0000");

        // 4. Cancel original voucher (Alt+X) preserves voucher number & reverses balance
        Voucher cancelled = voucherService.cancelVoucher(saved.id());
        assertThat(cancelled.status()).isEqualTo(VoucherStatus.CANCELLED);
        assertThat(cancelled.voucherNumber()).isEqualTo("1");
        assertThat(ledgerRepo.findById(rent.id()).orElseThrow().currentBalance()).isEqualByComparingTo("7500.0000");

        // 4b. Alter & Restore cancelled voucher #1 -> restores to POSTED and applies new balance without double-reversing
        Voucher restored = voucherService.updateVoucher(cancelled.id(), new Voucher(
                cancelled.id(), cancelled.voucherNumber(), cancelled.voucherTypeId(), cancelled.voucherTypeCode(),
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, null, null, "Restored April Rent",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rent.id(), rent.name(), DrCr.DR, new BigDecimal("2500"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("2500"), null, null, null, null)
                ),
                List.of()
        ));
        assertThat(restored.status()).isEqualTo(VoucherStatus.POSTED);
        assertThat(restored.voucherNumber()).isEqualTo("1");
        assertThat(ledgerRepo.findById(rent.id()).orElseThrow().currentBalance()).isEqualByComparingTo("10000.0000");

        // 5. Contra rejects non-Cash/Bank ledgers
        Voucher invalidContra = new Voucher(
                0L, null, 0L, VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 6), LocalDate.of(2026, 4, 6),
                null, null, null, null, "Invalid Contra",
                MoneyUtils.ZERO, VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, rent.id(), rent.name(), DrCr.DR, new BigDecimal("1000"), null, null, null, null),
                        new VoucherEntry(0L, 2, cash.id(), cash.name(), DrCr.CR, new BigDecimal("1000"), null, null, null, null)
                ),
                List.of()
        );
        assertThatThrownBy(() -> voucherService.postVoucher(invalidContra))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("Contra voucher only allows Cash or Bank ledgers");

        companyService.shutActiveCompany();
    }
}

package app.vercel.originsd.hisaboerp.features.company;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyBackupService;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.domain.BackupManifest;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.GstTaxability;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyLifecycleAndBackupTest {

    @TempDir
    Path tempDir;

    @Test
    void createsCompanySeeds28GroupsAndSupportsHbkBackupRestore() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);
        SqliteCompanyRepository companyRepo = new SqliteCompanyRepository();
        CompanyService companyService = new CompanyService(
                config, companyRepo, new DefaultCompanySeeder(), new EventBus());

        ActiveCompanySession session = companyService.createCompany(
                "OriginSD Demo Pvt Ltd", "West Bengal", "19", "19ABCDE1234F1Z5",
                LocalDate.of(2026, 4, 1)
        );
        assertThat(session.getProfile().companyCode()).isEqualTo("10000");
        assertThat(Files.exists(tempDir.resolve("data").resolve("10000").resolve("company.hisabo"))).isTrue();

        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService accountService = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo,
                ledgerRepo,
                session.getTransactionManager(),
                session.getAuditLogService()
        );

        List<AccountGroup> groups = accountService.listAllGroups();
        assertThat(groups).hasSize(28);
        assertThat(accountService.listActiveLedgers())
                .extracting(Ledger::name)
                .containsExactlyInAnyOrder("Cash", "Profit & Loss A/c");

        AccountGroup bankGroup = groups.stream()
                .filter(g -> g.name().equals("Bank Accounts"))
                .findFirst()
                .orElseThrow();

        Ledger hdfc = accountService.createLedger(
                "HDFC Bank", bankGroup.id(), new BigDecimal("50000"), DrCr.DR, null, "19"
        );
        assertThat(hdfc.currentBalance()).isEqualByComparingTo("50000.0000");

        InventoryMasterService invService = new InventoryMasterService(
                new SqliteStockItemRepository(session.getTransactionManager()),
                session.getTransactionManager(),
                session.getAuditLogService()
        );
        long nosId = invService.listUnits().getFirst().id();
        StockItem item = invService.createStockItem(
                "ThinkPad X1", null, nosId, "8471", GstTaxability.TAXABLE,
                new BigDecimal("18"), new BigDecimal("5"), new BigDecimal("95000")
        );
        assertThat(item.currentValue()).isEqualByComparingTo("475000.0000");

        companyService.shutActiveCompany();

        // Backup & Restore (.hbk)
        CompanyBackupService backupService = new CompanyBackupService(companyRepo);
        Path hbkFile = tempDir.resolve("backups").resolve("demo.hbk");
        BackupManifest manifest = backupService.createBackup(session.getCompanyDirectory(), hbkFile);
        assertThat(Files.exists(hbkFile)).isTrue();
        assertThat(manifest.sha256Checksum()).hasSize(64);

        Path restoredDir = tempDir.resolve("data").resolve("10001");
        CompanyProfile restored = backupService.restoreBackup(hbkFile, restoredDir);
        assertThat(restored.name()).isEqualTo("OriginSD Demo Pvt Ltd");

        ActiveCompanySession restoredSession = companyService.openCompany(restoredDir);
        SqliteLedgerRepository restoredLedgerRepo = new SqliteLedgerRepository(restoredSession.getTransactionManager());
        assertThat(restoredLedgerRepo.findByName("HDFC Bank")).isPresent();
        companyService.shutActiveCompany();
    }
}

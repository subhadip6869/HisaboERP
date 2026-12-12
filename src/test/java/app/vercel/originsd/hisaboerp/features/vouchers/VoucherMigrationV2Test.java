package app.vercel.originsd.hisaboerp.features.vouchers;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.database.ConnectionManager;
import app.vercel.originsd.hisaboerp.core.database.FlywayMigrationRunner;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class VoucherMigrationV2Test {

    @TempDir
    Path tempDir;

    @Test
    void migratesV2TablesColumnsAndPersistsPerCompanyF12Config() {
        Path dbFile = tempDir.resolve("20001").resolve("company.sqlite");
        MigrateResult result = FlywayMigrationRunner.migrate(dbFile);
        assertThat(Integer.parseInt(result.targetSchemaVersion)).isGreaterThanOrEqualTo(2);

        try (ConnectionManager cm = new ConnectionManager(dbFile)) {
            TransactionManager tm = new TransactionManager(cm);
            tm.executeReadOnly(conn -> {
                Set<String> tables = new HashSet<>();
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery(
                             "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")) {
                    while (rs.next()) {
                        tables.add(rs.getString(1));
                    }
                }
                assertThat(tables).contains(
                        "bill_allocations",
                        "bank_allocations",
                        "voucher_item_lines",
                        "voucher_configurations"
                );

                Set<String> voucherCols = new HashSet<>();
                try (Statement st = conn.createStatement();
                     ResultSet rs = st.executeQuery("PRAGMA table_info(vouchers)")) {
                    while (rs.next()) {
                        voucherCols.add(rs.getString("name"));
                    }
                }
                assertThat(voucherCols).contains(
                        "entry_mode", "original_invoice_no", "original_invoice_date",
                        "note_reason", "statutory_adjustment_reason", "dispatch_details"
                );
                return null;
            });

            SqliteVoucherConfigRepository configRepo = new SqliteVoucherConfigRepository(tm);
            assertThat(configRepo.loadConfig()).isEqualTo(VoucherF12Config.defaults());

            VoucherF12Config updated = new VoucherF12Config(
                    SideLabelStyle.BY_TO, false, true, true, true, true, false, true, true
            );
            configRepo.saveConfig(updated);
            assertThat(configRepo.loadConfig()).isEqualTo(updated);
        }
    }

    @Test
    void enablesBillWiseByDefaultForDebtorsAndCreditorsOnly() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService companyService = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        ActiveCompanySession session = companyService.createCompany(
                "BillWise Co", "West Bengal", "19", null, LocalDate.of(2026, 4, 1)
        );
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
        AccountMasterService acct = new AccountMasterService(
                new SqliteAccountGroupRepository(session.getTransactionManager()),
                ledgerRepo, ledgerRepo, session.getTransactionManager(), session.getAuditLogService()
        );

        AccountGroup debtors = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Sundry Debtors")).findFirst().orElseThrow();
        AccountGroup expenses = acct.listAllGroups().stream()
                .filter(g -> g.name().equals("Indirect Expenses")).findFirst().orElseThrow();

        Ledger customer = acct.createLedger("Beta Traders", debtors.id(), BigDecimal.ZERO, DrCr.DR, null, "19");
        Ledger rent = acct.createLedger("Office Rent", expenses.id(), BigDecimal.ZERO, DrCr.DR, null, "19");

        assertThat(customer.billWiseEnabled()).isTrue();
        assertThat(rent.billWiseEnabled()).isFalse();

        companyService.shutActiveCompany();
    }
}

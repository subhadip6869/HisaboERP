package app.vercel.originsd.hisaboerp.features.accounts;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import app.vercel.originsd.hisaboerp.app.AppPaths;
import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.audit.AuditLogEntry;
import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService.LedgerSaveRequest;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountNature;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.BalanceResult;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.OpeningBalanceSummary;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BalanceSheetReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ProfitAndLossReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.TrialBalanceReportGenerator;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstRegistrationType;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;
import app.vercel.originsd.hisaboerp.core.theme.Theme;
import app.vercel.originsd.hisaboerp.core.theme.ThemeManager;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountsMasterUpgradeTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void initFx() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
            latch.await(5, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            // Already started
        }
        Platform.setImplicitExit(false);
    }

    private ActiveCompanySession bootstrapCompany(String name) {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        CompanyService cs = new CompanyService(
                new AppConfigService(paths),
                new SqliteCompanyRepository(),
                new DefaultCompanySeeder(),
                new EventBus()
        );
        return cs.createCompany(name, "West Bengal", "19", null, LocalDate.of(2026, 4, 1));
    }

    private AccountMasterService createAccountService(ActiveCompanySession session) {
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        return new AccountMasterService(
                new SqliteAccountGroupRepository(tm),
                ledgerRepo,
                ledgerRepo,
                tm,
                session.getAuditLogService()
        );
    }

    private VoucherService createVoucherService(ActiveCompanySession session) {
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        SqliteVoucherRepository vchRepo = new SqliteVoucherRepository(tm);
        SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
        SqliteVoucherConfigRepository cfgRepo = new SqliteVoucherConfigRepository(tm);
        return new VoucherService(
                vchRepo, vchRepo, ledgerRepo, ledgerRepo, stockRepo,
                VoucherService.defaultStrategyRegistry(ledgerRepo, cfgRepo),
                tm, session.getAuditLogService()
        );
    }

    @Test
    void updatingOpeningBalanceWithPostedVouchersRecalculatesCurrentBalanceAndWritesAuditLog() {
        ActiveCompanySession session = bootstrapCompany("Reconcile Co");
        AccountMasterService acct = createAccountService(session);
        VoucherService vch = createVoucherService(session);
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));

        Ledger cash = acct.listActiveLedgers().stream()
                .filter(l -> "Cash".equalsIgnoreCase(l.name()))
                .findFirst().orElseThrow();
        Ledger bank = acct.createLedger("HDFC Current A/c", groups.get("Bank Accounts").id(),
                new BigDecimal("10000.00"), DrCr.DR, null, "19");

        // Post Receipt of 2500.50 into HDFC Current A/c (Debit HDFC +2500.50, Credit Cash -2500.50)
        Voucher contra = new Voucher(
                0L, null, 0L, VoucherParentType.CONTRA,
                LocalDate.of(2026, 4, 5), LocalDate.of(2026, 4, 5),
                null, null, null, null, "Cash deposit",
                new BigDecimal("2500.50"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.CR, new BigDecimal("2500.50"), null, null, null, null),
                        new VoucherEntry(0L, 2, bank.id(), bank.name(), DrCr.DR, new BigDecimal("2500.50"), null, null, null, null)
                ),
                List.of()
        );
        vch.postVoucher(contra);

        // Update HDFC opening balance from 10,000.00 Dr to 15,000.25 Dr -> Current becomes 17,500.75 Dr
        Ledger updated = acct.updateLedger(bank.id(), new LedgerSaveRequest(
                bank.name(), "HDFC-01", bank.groupId(),
                new BigDecimal("15000.25"), DrCr.DR,
                GstRegistrationType.REGULAR, null, null, "19", "West Bengal",
                null, null, null, false, 0, BigDecimal.ZERO,
                "Reconcile Co", "123456789012", "HDFC0000123", "HDFC Bank", "Park Street",
                null, null, BigDecimal.ZERO, false, null, false
        ));

        assertThat(updated.openingBalance()).isEqualByComparingTo("15000.2500");
        assertThat(updated.openingBalanceType()).isEqualTo(DrCr.DR);
        assertThat(updated.currentBalance()).isEqualByComparingTo("17500.7500");
        assertThat(updated.currentBalanceType()).isEqualTo(DrCr.DR);
        assertThat(updated.bankBranch()).isEqualTo("Park Street");
        assertThat(updated.bankAccountHolder()).isEqualTo("Reconcile Co");

        // System ledger Cash can also update its Opening Balance while flipping side if needed
        Ledger updatedCash = acct.updateLedger(cash.id(), new LedgerSaveRequest(
                cash.name(), null, cash.groupId(),
                new BigDecimal("5000.00"), DrCr.DR,
                GstRegistrationType.REGULAR, null, null, null, null,
                null, null, null, false, 0, BigDecimal.ZERO,
                null, null, null, null, null, null, null, BigDecimal.ZERO, false, null, false
        ));
        // Cash: 5000.00 Dr opening - 2500.50 Cr posted voucher = 2499.50 Dr
        assertThat(updatedCash.currentBalance()).isEqualByComparingTo("2499.5000");
        assertThat(updatedCash.currentBalanceType()).isEqualTo(DrCr.DR);

        // Audit log recorded old vs new opening balance
        List<AuditLogEntry> logs = session.getAuditLogService().findByEntity("LEDGER", bank.id());
        assertThat(logs).anyMatch(log ->
                log.beforeSnapshot() != null && log.beforeSnapshot().contains("10000.0000 DR")
                        && log.afterSnapshot() != null && log.afterSnapshot().contains("15000.2500 DR"));

        // Pure domain helper flips side cleanly when Cr exceeds Dr + opening
        BalanceResult flipped = OpeningBalanceReconciler.recalculateCurrentBalance(
                new BigDecimal("1000.00"), DrCr.DR,
                new BigDecimal("200.00"), new BigDecimal("1500.00"));
        assertThat(flipped.balance()).isEqualByComparingTo("300.0000");
        assertThat(flipped.side()).isEqualTo(DrCr.CR);
    }

    @Test
    void computesOpeningBalanceDifferenceAndReflectsInTrialBalanceAndBalanceSheet() {
        ActiveCompanySession session = bootstrapCompany("Opening Diff Co");
        AccountMasterService acct = createAccountService(session);
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));

        Ledger cash = acct.listActiveLedgers().stream()
                .filter(l -> "Cash".equalsIgnoreCase(l.name()))
                .findFirst().orElseThrow();
        acct.updateLedger(cash.id(), new LedgerSaveRequest(
                cash.name(), null, cash.groupId(),
                new BigDecimal("25000.00"), DrCr.DR,
                GstRegistrationType.REGULAR, null, null, null, null,
                null, null, null, false, 0, BigDecimal.ZERO,
                null, null, null, null, null, null, null, BigDecimal.ZERO, false, null, false
        ));
        acct.createLedger("Owner Capital", groups.get("Capital Account").id(),
                new BigDecimal("15000.00"), DrCr.CR, null, "19");

        OpeningBalanceSummary summary = acct.computeOpeningBalanceSummary();
        assertThat(summary.totalOpeningDr()).isEqualByComparingTo("25000.0000");
        assertThat(summary.totalOpeningCr()).isEqualByComparingTo("15000.0000");
        assertThat(summary.netDifference()).isEqualByComparingTo("10000.0000");
        assertThat(summary.excessSide()).isEqualTo(DrCr.DR);
        assertThat(summary.balancingSide()).isEqualTo(DrCr.CR);
        assertThat(summary.isBalanced()).isFalse();

        // Trial Balance & Balance Sheet automatically reflect Difference in Opening Balances (10,000.00 Cr)
        var tm = session.getTransactionManager();
        SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
        ProfitAndLossReportGenerator pnl = new ProfitAndLossReportGenerator(tm);
        TrialBalanceReportGenerator tbGen = new TrialBalanceReportGenerator(ledgerRepo);
        BalanceSheetReportGenerator bsGen = new BalanceSheetReportGenerator(tm, pnl);

        ReportFilter filter = new ReportFilter(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31), null, true);
        ReportResult tb = tbGen.generate(filter);
        ReportRow tbDiffRow = tb.rows().stream()
                .filter(r -> "Difference in Opening Balances".equals(r.particulars()))
                .findFirst().orElseThrow();
        assertThat(tbDiffRow.creditAmount()).isEqualByComparingTo("10000.0000");
        assertThat(tb.totalDebit()).isEqualByComparingTo("25000.0000");
        assertThat(tb.totalCredit()).isEqualByComparingTo("25000.0000");

        ReportResult bs = bsGen.generate(filter);
        ReportRow bsDiffRow = bs.rows().stream()
                .filter(r -> "Difference in Opening Balances".equals(r.particulars()))
                .findFirst().orElseThrow();
        assertThat(bsDiffRow.creditAmount()).isEqualByComparingTo("10000.0000");
        assertThat(bs.totalDebit()).isEqualByComparingTo("25000.0000");
        assertThat(bs.totalCredit()).isEqualByComparingTo("25000.0000");
    }

    @Test
    void blocksSystemLedgerDeletionLocksProfitAndLossIdentityAndBlocksDeleteWithPostedVouchers() {
        ActiveCompanySession session = bootstrapCompany("Guard Co");
        AccountMasterService acct = createAccountService(session);
        VoucherService vch = createVoucherService(session);
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));

        Ledger cash = acct.listActiveLedgers().stream()
                .filter(l -> "Cash".equalsIgnoreCase(l.name()))
                .findFirst().orElseThrow();
        Ledger pnl = acct.listActiveLedgers().stream()
                .filter(l -> "Profit & Loss A/c".equalsIgnoreCase(l.name()))
                .findFirst().orElseThrow();

        // System ledgers cannot be deleted
        assertThatThrownBy(() -> acct.deleteLedger(cash.id()))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("cannot be deleted");
        assertThatThrownBy(() -> acct.deleteLedger(pnl.id()))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("cannot be deleted");

        // Profit & Loss A/c name and group are locked
        assertThatThrownBy(() -> acct.updateLedger(pnl.id(), new LedgerSaveRequest(
                "Renamed P&L", null, pnl.groupId(),
                BigDecimal.ZERO, DrCr.CR,
                GstRegistrationType.REGULAR, null, null, null, null,
                null, null, null, false, 0, BigDecimal.ZERO,
                null, null, null, null, null, null, null, BigDecimal.ZERO, false, null, false
        ))).isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("locked");

        // Custom ledger with posted voucher cannot be deleted
        Ledger rent = acct.createLedger("Office Rent", groups.get("Indirect Expenses").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");
        vch.postVoucher(new Voucher(
                0L, null, 0L, VoucherParentType.PAYMENT,
                LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 10),
                null, null, null, null, "Rent paid",
                new BigDecimal("3500.00"), VoucherStatus.POSTED, false, "19",
                List.of(
                        new VoucherEntry(0L, 1, cash.id(), cash.name(), DrCr.CR, new BigDecimal("3500.00"), null, null, null, null),
                        new VoucherEntry(0L, 2, rent.id(), rent.name(), DrCr.DR, new BigDecimal("3500.00"), null, null, null, null)
                ),
                List.of()
        ));

        assertThatThrownBy(() -> acct.deleteLedger(rent.id()))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("Cannot delete ledger: used in 1 voucher");

        // Ledger with zero vouchers CAN be soft-deleted and its name can be reused immediately
        Ledger unused = acct.createLedger("Unused Stationery", groups.get("Indirect Expenses").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");
        acct.deleteLedger(unused.id());
        assertThat(acct.listActiveLedgers()).noneMatch(l -> l.id() == unused.id());

        Ledger recreated = acct.createLedger("Unused Stationery", groups.get("Indirect Expenses").id(),
                new BigDecimal("100.00"), DrCr.DR, null, "19");
        assertThat(recreated.id()).isNotEqualTo(unused.id());
        assertThat(recreated.name()).isEqualTo("Unused Stationery");

        // Deleting and recreating a second time (even with different casing) also succeeds
        acct.deleteLedger(recreated.id());
        Ledger recreatedAgain = acct.createLedger("unused stationery", groups.get("Indirect Expenses").id(),
                BigDecimal.ZERO, DrCr.DR, null, "19");
        assertThat(recreatedAgain.id()).isNotEqualTo(recreated.id());
    }

    @Test
    void validatesCustomSubGroupsInheritanceAndSystemGroupGuardsAndLoadsFxml() throws Exception {
        ActiveCompanySession session = bootstrapCompany("Group Co");
        AccountMasterService acct = createAccountService(session);
        Map<String, AccountGroup> groups = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::name, g -> g));

        assertThat(acct.listAllGroups()).hasSize(28);
        AccountGroup sundryDebtors = groups.get("Sundry Debtors");
        assertThat(sundryDebtors.systemDefault()).isTrue();

        // System-seeded group cannot be modified or deleted
        assertThatThrownBy(() -> acct.deleteSubGroup(sundryDebtors.id()))
                .isInstanceOf(AccountingValidationException.class);

        // Create custom sub-group under Sundry Debtors inheriting ASSET nature & PARTY category
        AccountGroup wbDebtors = acct.createSubGroup("West Bengal Debtors", sundryDebtors.id());
        assertThat(wbDebtors.nature()).isEqualTo(AccountNature.ASSET);
        assertThat(wbDebtors.systemDefault()).isFalse();

        Map<Long, AccountGroup> byId = acct.listAllGroups().stream()
                .collect(Collectors.toMap(AccountGroup::id, g -> g));
        assertThat(OpeningBalanceReconciler.resolveFormCategory(wbDebtors, byId))
                .isEqualTo(OpeningBalanceReconciler.LedgerFormCategory.PARTY);

        // Ledger created under custom sub-group inherits GSTIN metadata extraction
        String gstPrefix = "19AAACW1234F1Z";
        String strictGstin = gstPrefix + GstinValidator.computeCheckDigit(gstPrefix).orElseThrow();
        Ledger party = acct.createLedger(new LedgerSaveRequest(
                "Bengal Distributors", "BD-01", wbDebtors.id(),
                new BigDecimal("12000.00"), DrCr.DR,
                GstRegistrationType.REGULAR, strictGstin, null, null, null,
                "Park Circus, Kolkata", "9830012345", "sales@bengal.in",
                true, 30, new BigDecimal("100000.00"),
                null, null, null, null, null, null, null, BigDecimal.ZERO, false, null, false
        ));
        assertThat(party.stateCode()).isEqualTo("19");
        assertThat(party.stateName()).isEqualTo("West Bengal");
        assertThat(party.pan()).isEqualTo("AAACW1234F");

        // Cannot delete custom group while it still contains a ledger
        assertThatThrownBy(() -> acct.deleteSubGroup(wbDebtors.id()))
                .isInstanceOf(AccountingValidationException.class)
                .hasMessageContaining("contains 1 ledger");

        // Verify upgraded AccountsMasterView.fxml loads cleanly
        FXMLLoader loader = new FXMLLoader(AccountsMasterUpgradeTest.class.getResource(
                "/app/vercel/originsd/hisaboerp/features/accounts/AccountsMasterView.fxml"));
        Parent view = loader.load();
        assertThat(view).isNotNull();
        assertThat(loader.<Object>getController()).isNotNull();
    }

    @Test
    void tableRowTextColorStaysDarkWhenSwitchingDarkBackToLightAndChangingSelection() throws Exception {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        ThemeManager themeManager = new ThemeManager(new AppConfigService(paths));

        java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                TableView<String> table = new TableView<>(FXCollections.observableArrayList("Row One", "Row Two"));
                TableColumn<String, String> col = new TableColumn<>("Name");
                col.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue()));
                table.getColumns().add(col);

                Scene scene = new Scene(table, 400, 200);
                themeManager.attachScene(scene);
                stage.setScene(scene);
                stage.show();

                // Toggle Light -> Dark -> Light, then select row 0 and move selection to row 1
                themeManager.applyTheme(Theme.HISABO_DARK);
                themeManager.applyTheme(Theme.HISABO_LIGHT);
                table.applyCss();
                table.layout();

                table.getSelectionModel().select(0);
                table.applyCss();
                table.layout();
                table.getSelectionModel().select(1);
                table.applyCss();
                table.layout();

                TableRow<?> row0 = table.lookupAll(".table-row-cell").stream()
                        .filter(TableRow.class::isInstance)
                        .map(TableRow.class::cast)
                        .filter(r -> r.getIndex() == 0)
                        .findFirst()
                        .orElseThrow();
                Text textNode = (Text) row0.lookup(".text");
                assertThat(textNode).isNotNull();
                Color fill = (Color) textNode.getFill();
                // Must be dark (#0F172A), never light/white (#F1F5F9 / #FFFFFF)
                assertThat(fill.getBrightness()).isLessThan(0.3);
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                stage.hide();
                latch.countDown();
            }
        });
        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        if (failure.get() != null) {
            throw new AssertionError("Theme table text test failed", failure.get());
        }
    }
}

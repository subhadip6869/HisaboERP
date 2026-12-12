package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.core.keyboard.FocusStack;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutRegistry;
import app.vercel.originsd.hisaboerp.core.keyboard.SingleKeyHotkeyHandler;
import app.vercel.originsd.hisaboerp.core.keyboard.TallyKeymapEngine;
import app.vercel.originsd.hisaboerp.core.theme.ThemeManager;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.application.CostCentreService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentreRepository;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.DefaultCompanySeeder;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteAccountGroupRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteCostCentreRepository;
import app.vercel.originsd.hisaboerp.features.accounts.infrastructure.SqliteLedgerRepository;
import app.vercel.originsd.hisaboerp.features.statutory.infrastructure.SqliteTdsRepository;
import app.vercel.originsd.hisaboerp.features.banking.application.BankReconciliationService;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyBackupService;
import app.vercel.originsd.hisaboerp.features.company.application.CompanyService;
import app.vercel.originsd.hisaboerp.features.company.infrastructure.SqliteCompanyRepository;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
import app.vercel.originsd.hisaboerp.features.reports.application.ReportService;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BalanceSheetReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.BillsAgeingReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.CostCentreSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.DayBookReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.GstSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.Gstr1HsnSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ItemStockLedgerReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.LedgerStatementReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.ProfitAndLossReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.StockSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.TdsSummaryReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.infrastructure.TrialBalanceReportGenerator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.BillAllocationService;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherQueryRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.SqliteVoucherRepository;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * Lightweight manual Constructor-Injection container for HisaboERP.
 * Keeps startup under 2 seconds with zero reflection or framework overhead.
 */
public final class ApplicationContext {

    private final AppPaths appPaths;
    private final AppConfigService configService;
    private final EventBus eventBus;
    private final ThemeManager themeManager;
    private final FocusStack focusStack;
    private final ShortcutRegistry shortcutRegistry;
    private final SingleKeyHotkeyHandler singleKeyHandler;
    private final TallyKeymapEngine keymapEngine;
    private final CompanyService companyService;
    private final CompanyBackupService companyBackupService;

    private ApplicationContext(
            AppPaths appPaths,
            AppConfigService configService,
            EventBus eventBus,
            ThemeManager themeManager,
            FocusStack focusStack,
            ShortcutRegistry shortcutRegistry,
            SingleKeyHotkeyHandler singleKeyHandler,
            TallyKeymapEngine keymapEngine,
            CompanyService companyService,
            CompanyBackupService companyBackupService
    ) {
        this.appPaths = Objects.requireNonNull(appPaths, "appPaths");
        this.configService = Objects.requireNonNull(configService, "configService");
        this.eventBus = Objects.requireNonNull(eventBus, "eventBus");
        this.themeManager = Objects.requireNonNull(themeManager, "themeManager");
        this.focusStack = Objects.requireNonNull(focusStack, "focusStack");
        this.shortcutRegistry = Objects.requireNonNull(shortcutRegistry, "shortcutRegistry");
        this.singleKeyHandler = Objects.requireNonNull(singleKeyHandler, "singleKeyHandler");
        this.keymapEngine = Objects.requireNonNull(keymapEngine, "keymapEngine");
        this.companyService = Objects.requireNonNull(companyService, "companyService");
        this.companyBackupService = Objects.requireNonNull(companyBackupService, "companyBackupService");
    }

    /**
     * Bootstraps core services using OS-standard user-specific directories.
     */
    public static ApplicationContext bootstrap() {
        AppPaths paths = AppPaths.resolveDefault();
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);
        EventBus bus = new EventBus();
        ThemeManager themeManager = new ThemeManager(config);
        FocusStack focusStack = new FocusStack();
        ShortcutRegistry shortcutRegistry = new ShortcutRegistry();
        SingleKeyHotkeyHandler singleKeyHandler = new SingleKeyHotkeyHandler();
        TallyKeymapEngine keymapEngine = new TallyKeymapEngine(shortcutRegistry, singleKeyHandler, focusStack);

        SqliteCompanyRepository companyRepo = new SqliteCompanyRepository();
        CompanyService companyService = new CompanyService(
                config,
                companyRepo,
                new DefaultCompanySeeder(),
                bus
        );
        CompanyBackupService backupService = new CompanyBackupService(companyRepo);

        return new ApplicationContext(
                paths, config, bus, themeManager,
                focusStack, shortcutRegistry, singleKeyHandler, keymapEngine,
                companyService, backupService
        );
    }

    public Optional<AccountMasterService> createAccountMasterService() {
        return companyService.getActiveSession().map(session -> {
            SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
            return new AccountMasterService(
                    new SqliteAccountGroupRepository(session.getTransactionManager()),
                    ledgerRepo,
                    ledgerRepo,
                    session.getTransactionManager(),
                    session.getAuditLogService()
            );
        });
    }

    public Optional<InventoryMasterService> createInventoryMasterService() {
        return companyService.getActiveSession().map(session -> new InventoryMasterService(
                new SqliteStockItemRepository(session.getTransactionManager()),
                session.getTransactionManager(),
                session.getAuditLogService()
        ));
    }

    public Optional<CostCentreRepository> createCostCentreRepository() {
        return companyService.getActiveSession().map(session ->
                new SqliteCostCentreRepository(session.getTransactionManager()));
    }

    public Optional<CostCentreService> createCostCentreService() {
        return companyService.getActiveSession().map(session -> new CostCentreService(
                new SqliteCostCentreRepository(session.getTransactionManager()),
                session.getTransactionManager(),
                session.getAuditLogService()
        ));
    }

    public Optional<SqliteTdsRepository> createTdsRepository() {
        return companyService.getActiveSession().map(session ->
                new SqliteTdsRepository(session.getTransactionManager()));
    }

    public Optional<VoucherService> createVoucherService() {
        return companyService.getActiveSession().map(session -> {
            SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(session.getTransactionManager());
            SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(session.getTransactionManager());
            SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(session.getTransactionManager());
            SqliteVoucherConfigRepository configRepo = new SqliteVoucherConfigRepository(session.getTransactionManager());
            return new VoucherService(
                    voucherRepo,
                    voucherRepo,
                    ledgerRepo,
                    ledgerRepo,
                    stockRepo,
                    VoucherService.defaultStrategyRegistry(ledgerRepo, configRepo),
                    session.getTransactionManager(),
                    session.getAuditLogService()
            );
        });
    }

    public Optional<VoucherPostingOrchestrator> createVoucherPostingOrchestrator() {
        return companyService.getActiveSession().map(session -> {
            SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(session.getTransactionManager());
            return new VoucherPostingOrchestrator(
                    createVoucherService().orElseThrow(),
                    new BillAllocationService(voucherRepo)
            );
        });
    }

    public Optional<VoucherConfigRepository> createVoucherConfigRepository() {
        return companyService.getActiveSession()
                .map(session -> new SqliteVoucherConfigRepository(session.getTransactionManager()));
    }

    public Optional<VoucherQueryRepository> createVoucherQueryRepository() {
        return companyService.getActiveSession()
                .map(session -> new SqliteVoucherRepository(session.getTransactionManager()));
    }

    public Optional<LedgerQueryRepository> createLedgerQueryRepository() {
        return companyService.getActiveSession()
                .map(session -> new SqliteLedgerRepository(session.getTransactionManager()));
    }

    public Optional<StockItemRepository> createStockItemRepository() {
        return companyService.getActiveSession()
                .map(session -> new SqliteStockItemRepository(session.getTransactionManager()));
    }

    public Optional<ReportService> createReportService() {
        return companyService.getActiveSession().map(session -> {
            var tm = session.getTransactionManager();
            SqliteLedgerRepository ledgerRepo = new SqliteLedgerRepository(tm);
            SqliteVoucherRepository voucherRepo = new SqliteVoucherRepository(tm);
            SqliteStockItemRepository stockRepo = new SqliteStockItemRepository(tm);
            ProfitAndLossReportGenerator pnl = new ProfitAndLossReportGenerator(tm, stockRepo);
            return new ReportService(java.util.List.of(
                    new TrialBalanceReportGenerator(ledgerRepo),
                    pnl,
                    new BalanceSheetReportGenerator(tm, pnl),
                    new DayBookReportGenerator(voucherRepo),
                    new LedgerStatementReportGenerator(ledgerRepo, tm),
                    new StockSummaryReportGenerator(stockRepo),
                    new ItemStockLedgerReportGenerator(stockRepo, tm),
                    new CostCentreSummaryReportGenerator(tm),
                    new BillsAgeingReportGenerator(ReportType.BILLS_RECEIVABLE_AGEING, tm),
                    new BillsAgeingReportGenerator(ReportType.BILLS_PAYABLE_AGEING, tm),
                    new GstSummaryReportGenerator(ReportType.GSTR_1, tm),
                    new Gstr1HsnSummaryReportGenerator(tm),
                    new GstSummaryReportGenerator(ReportType.GSTR_3B, tm),
                    new TdsSummaryReportGenerator(tm)
            ));
        });
    }

    public Optional<BankReconciliationService> createBankReconciliationService() {
        return companyService.getActiveSession().map(session -> new BankReconciliationService(
                session.getTransactionManager(),
                session.getAuditLogService()
        ));
    }

    public AppPaths getAppPaths() {
        return appPaths;
    }

    public AppConfigService getConfigService() {
        return configService;
    }

    public EventBus getEventBus() {
        return eventBus;
    }

    public ThemeManager getThemeManager() {
        return themeManager;
    }

    public FocusStack getFocusStack() {
        return focusStack;
    }

    public ShortcutRegistry getShortcutRegistry() {
        return shortcutRegistry;
    }

    public SingleKeyHotkeyHandler getSingleKeyHandler() {
        return singleKeyHandler;
    }

    public TallyKeymapEngine getKeymapEngine() {
        return keymapEngine;
    }

    public CompanyService getCompanyService() {
        return companyService;
    }

    public CompanyBackupService getCompanyBackupService() {
        return companyBackupService;
    }

    public Optional<ActiveCompanySession> getActiveSession() {
        return companyService.getActiveSession();
    }

    public Path getDefaultDataDirectory() {
        return configService.getCompanyDataDirectory();
    }

    /**
     * Releases any open resources cleanly on application exit.
     */
    public void shutdown() {
        companyService.shutActiveCompany();
    }
}

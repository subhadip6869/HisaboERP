package app.vercel.originsd.hisaboerp.features.gateway.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.keyboard.CalculatorEvaluator;
import app.vercel.originsd.hisaboerp.core.keyboard.FocusStack;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutKey;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutRegistry;
import app.vercel.originsd.hisaboerp.core.keyboard.SingleKeyHotkeyHandler;
import app.vercel.originsd.hisaboerp.core.navigation.AppRoute;
import app.vercel.originsd.hisaboerp.core.navigation.NavigationManager;
import app.vercel.originsd.hisaboerp.core.navigation.NavigationManager.NavigationEntry;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.core.theme.Theme;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.AccountsMasterController;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.QuickLedgerModal;
import app.vercel.originsd.hisaboerp.features.banking.presentation.BankingController;
import app.vercel.originsd.hisaboerp.features.company.domain.ActiveCompanyChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeaturesChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.presentation.CompanyFeaturesModal;
import app.vercel.originsd.hisaboerp.features.company.presentation.CompanyManagementController;
import app.vercel.originsd.hisaboerp.features.company.presentation.SettingsController;
import app.vercel.originsd.hisaboerp.features.inventory.presentation.InventoryMasterController;
import app.vercel.originsd.hisaboerp.features.io.presentation.DataExchangeController;
import app.vercel.originsd.hisaboerp.features.reports.domain.OpenReportDrillDownEvent;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.reports.presentation.ReportsController;
import app.vercel.originsd.hisaboerp.features.updates.presentation.UpdateDialog;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.OpenVoucherForAlterEvent;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherShellController;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.application.Platform;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Controller for the 4-zone HisaboERP desktop shell:
 * Top Command Header, Collapsible Left Navigation Rail (Ctrl+B),
 * Single-Screen Workspace driven by {@link NavigationManager},
 * and Bottom Contextual Shortcut & Calculator Dock (Ctrl+N).
 */
public class MainShellController {

    private static final DateTimeFormatter BANNER_DATE_FMT = DateTimeFormatter.ofPattern("d-MMM-yyyy");
    private static final DateTimeFormatter FULL_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d-MMM-yyyy");

    @FXML private BorderPane rootPane;
    @FXML private Button btnToggleRail;
    @FXML private Button btnCompanyFyPill;
    @FXML private TextField txtQuickJump;
    @FXML private Button btnPrint;
    @FXML private Button btnExport;
    @FXML private Button btnImport;
    @FXML private Button btnFeatures;
    @FXML private Button btnSettings;
    @FXML private Button btnUpdates;
    @FXML private Button btnThemeToggle;
    @FXML private Button btnSelectCompany;

    @FXML private VBox navRail;
    @FXML private Label secOverview;
    @FXML private Label secMasters;
    @FXML private Label secVouchers;
    @FXML private Label secStatutory;
    @FXML private Label secData;

    @FXML private Button navOverview;
    @FXML private Button navAccounts;
    @FXML private Button navInventory;
    @FXML private Button navContra;
    @FXML private Button navPayment;
    @FXML private Button navReceipt;
    @FXML private Button navJournal;
    @FXML private Button navSales;
    @FXML private Button navPurchase;
    @FXML private Button navGst;
    @FXML private Button navReports;
    @FXML private Button navBanking;
    @FXML private Button navCompanyInfo;
    @FXML private Button navDataExchange;

    @FXML private Label lblBreadcrumb;
    @FXML private Label lblActiveDateBanner;
    @FXML private StackPane workspaceSlot;
    @FXML private GridPane overviewPane;

    @FXML private Label lblSelectedCompanyName;
    @FXML private Label lblCurrentPeriod;
    @FXML private Label lblCurrentDate;

    @FXML private VBox calculatorPanel;
    @FXML private TextArea txtCalculatorHistory;
    @FXML private TextField txtCalculatorInput;
    @FXML private Label lblStatusDataPath;
    @FXML private Label lblFooterBrand;

    private ApplicationContext context;
    private NavigationManager navigationManager;
    private List<Button> navButtons;
    private List<Label> navSectionLabels;
    private List<Node> companyScopedControls;
    private Map<AppRoute, Button> routeToNavButton;
    private EventHandler<MouseEvent> outsideClickFocusFilter;
    private Scene attachedFocusFilterScene;
    private boolean railCollapsed = false;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        this.navButtons = List.of(
                navOverview, navAccounts, navInventory,
                navContra, navPayment, navReceipt, navJournal, navSales, navPurchase,
                navGst, navReports, navBanking, navCompanyInfo, navDataExchange
        );
        this.navSectionLabels = List.of(secOverview, secMasters, secVouchers, secStatutory, secData);
        this.companyScopedControls = List.of(
                navAccounts, navInventory,
                navContra, navPayment, navReceipt, navJournal, navSales, navPurchase,
                navGst, navReports, navBanking, navDataExchange,
                btnPrint, btnExport, btnImport, btnFeatures, txtQuickJump
        );
        this.routeToNavButton = Map.ofEntries(
                Map.entry(AppRoute.OVERVIEW, navOverview),
                Map.entry(AppRoute.ACCOUNTS, navAccounts),
                Map.entry(AppRoute.INVENTORY, navInventory),
                Map.entry(AppRoute.CONTRA, navContra),
                Map.entry(AppRoute.PAYMENT, navPayment),
                Map.entry(AppRoute.RECEIPT, navReceipt),
                Map.entry(AppRoute.JOURNAL, navJournal),
                Map.entry(AppRoute.SALES, navSales),
                Map.entry(AppRoute.PURCHASE, navPurchase),
                Map.entry(AppRoute.GST_RETURNS, navGst),
                Map.entry(AppRoute.REPORTS, navReports),
                Map.entry(AppRoute.BANKING, navBanking),
                Map.entry(AppRoute.COMPANY, navCompanyInfo),
                Map.entry(AppRoute.DATA_EXCHANGE, navDataExchange)
        );
        updateCompanyScopedControlsState(false);

        configureNavigationManager();

        LocalDate today = LocalDate.now();
        FinancialYear fy = FinancialYear.forDate(today);
        lblCurrentPeriod.setText(fy.formatPeriod());
        lblCurrentDate.setText(today.format(FULL_DATE_FMT));
        lblActiveDateBanner.setText("Date: " + today.format(BANNER_DATE_FMT));
        btnCompanyFyPill.setText("No Company Selected  •  " + fy.getLabel());
        lblStatusDataPath.setText("Data: " + context.getDefaultDataDirectory());
        if (lblFooterBrand != null) {
            lblFooterBrand.setText(HisaboApplication.APP_NAME + " v" + HisaboApplication.getAppVersion()
                    + "  •  " + HisaboApplication.VENDOR + " (originsd.vercel.app)");
        }
        updateThemeButtonLabel(context.getThemeManager().getCurrentTheme());

        registerGlobalShortcuts();
        registerNavigationHotkeys();

        context.getEventBus().subscribe(ActiveCompanyChangedEvent.class, this::onActiveCompanyChanged);
        context.getEventBus().subscribe(CompanyFeaturesChangedEvent.class, e ->
                Platform.runLater(() -> applyCompanyFeatures(e.features())));
        context.getEventBus().subscribe(OpenVoucherForAlterEvent.class, this::onOpenVoucherForAlter);
        context.getEventBus().subscribe(OpenReportDrillDownEvent.class, this::onOpenReportDrillDown);
        autoOpenLastCompany();
        installOutsideClickFocusClearer();
        installShellTooltips();
    }

    private void installShellTooltips() {
        TooltipHelper.installWithShortcut(btnToggleRail, "Toggle Navigation Rail", "Ctrl+B", "Expand or collapse the left module sidebar");
        TooltipHelper.bindDynamicText(btnCompanyFyPill);
        TooltipHelper.installOnTextField(txtQuickJump, "Quick Jump (Ctrl+K): type a screen, ledger, or voucher number and press Enter");
        TooltipHelper.installWithShortcut(btnPrint, "Print Active View / Voucher", "Alt+P", "Generate and preview printable PDF output");
        TooltipHelper.installWithShortcut(btnExport, "Export Data", "E", "Open Tally XML & Excel/PDF export tools");
        TooltipHelper.installWithShortcut(btnImport, "Import Data", "X", "Import Tally Prime XML masters and vouchers");
        TooltipHelper.installWithShortcut(btnFeatures, "Company Features", "F11", "Configure GST, Inventory, Cost Centres & Bill-by-Bill options");
        TooltipHelper.installWithShortcut(btnSettings, "Application Settings", null, "Configure preferences, paths, and defaults");
        TooltipHelper.installWithShortcut(btnUpdates, "Check for Updates", null, "Check for newer HisaboERP releases");
        TooltipHelper.installWithShortcut(btnThemeToggle, "Switch Theme", null, "Toggle between Origin Light and Origin Midnight Dark themes");
        TooltipHelper.installWithShortcut(btnSelectCompany, "Select or Create Company", "F1", "Switch active company or create a new company workspace");

        TooltipHelper.bindDynamicText(lblBreadcrumb);
        TooltipHelper.bindDynamicText(lblStatusDataPath);

        TooltipHelper.installWithShortcut(navOverview, "Dashboard", "O", "KPI overview, cash/bank summary, and recent activity");
        TooltipHelper.installWithShortcut(navAccounts, "Accounts & Ledgers", "A", "Chart of Accounts, Account Groups, Hierarchy Tree & Ledgers");
        TooltipHelper.installWithShortcut(navInventory, "Inventory & HSN", "I", "Stock Items, Alternate Units, Stock Groups, UQC Units & Godowns");
        TooltipHelper.installWithShortcut(navContra, "Contra Voucher", "F4", "Cash and Bank internal transfers");
        TooltipHelper.installWithShortcut(navPayment, "Payment Voucher", "F5", "Outgoing payments with Bill-by-Bill & Bank allocation");
        TooltipHelper.installWithShortcut(navReceipt, "Receipt Voucher", "F6", "Incoming receipts with Bill-by-Bill & Bank allocation");
        TooltipHelper.installWithShortcut(navJournal, "Journal Voucher", "F7", "Non-cash accounting adjustments & statutory entries");
        TooltipHelper.installWithShortcut(navSales, "Sales Invoice", "F8", "Item, Service/Accounting & As-Voucher sales billing with GST");
        TooltipHelper.installWithShortcut(navPurchase, "Purchase Bill", "F9", "Supplier bills, inward stock & Input GST ITC");
        TooltipHelper.installWithShortcut(navGst, "GST Returns", "G", "GSTR-1, GSTR-3B & HSN/SAC summary returns");
        TooltipHelper.installWithShortcut(navReports, "Financial Reports", "R", "Trial Balance, P&L, Balance Sheet, Day Book & Stock Summary");
        TooltipHelper.installWithShortcut(navBanking, "Banking & BRS", "K", "Bank Reconciliation Statement and instrument clearing");
        TooltipHelper.installWithShortcut(navCompanyInfo, "Company & Backup", "Alt+F3", "Manage companies, financial years, backups & restores");
        TooltipHelper.installWithShortcut(navDataExchange, "XML Migration", "X", "Tally Prime XML import and data migration");
    }

    private void installOutsideClickFocusClearer() {
        if (rootPane.getScene() != null) {
            attachOutsideClickFilter(rootPane.getScene());
        }
        rootPane.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (oldScene != null && outsideClickFocusFilter != null && oldScene == attachedFocusFilterScene) {
                oldScene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsideClickFocusFilter);
                attachedFocusFilterScene = null;
            }
            if (newScene != null) {
                attachOutsideClickFilter(newScene);
            }
        });
    }

    private void attachOutsideClickFilter(Scene scene) {
        if (attachedFocusFilterScene != null && outsideClickFocusFilter != null) {
            attachedFocusFilterScene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsideClickFocusFilter);
        }
        outsideClickFocusFilter = NavigationManager.createOutsideClickFocusFilter(scene, workspaceSlot);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsideClickFocusFilter);
        attachedFocusFilterScene = scene;
    }

    private void configureNavigationManager() {
        this.navigationManager = new NavigationManager(workspaceSlot);
        this.navigationManager.setUnsavedDiscardConfirmer(this::confirmDiscardUnsavedChanges);
        this.navigationManager.setOverviewEntrySupplier(() -> new NavigationEntry(
                AppRoute.OVERVIEW,
                "Overview",
                overviewPane,
                null,
                () -> context.getShortcutRegistry().clearScreenBindings(),
                null
        ));

        lblBreadcrumb.textProperty().bind(navigationManager.breadcrumbProperty());
        navigationManager.currentRouteProperty().addListener((obs, oldRoute, newRoute) ->
                setActiveNavButton(routeToNavButton.get(newRoute))
        );
        navigationManager.forceResetToOverview();
    }

    private boolean confirmDiscardUnsavedChanges() {
        Alert confirm = new Alert(
                Alert.AlertType.CONFIRMATION,
                "You have unsaved changes on this screen. Discard changes and leave?",
                ButtonType.YES, ButtonType.NO
        );
        confirm.setTitle("Unsaved Changes");
        confirm.setHeaderText(null);
        if (rootPane.getScene() != null) {
            if (rootPane.getScene().getWindow() != null) {
                confirm.initOwner(rootPane.getScene().getWindow());
            }
            confirm.getDialogPane().getStylesheets().addAll(rootPane.getScene().getStylesheets());
        }
        Button noBtn = (Button) confirm.getDialogPane().lookupButton(ButtonType.NO);
        if (noBtn != null) {
            noBtn.setDefaultButton(true);
        }
        return confirm.showAndWait().orElse(ButtonType.NO) == ButtonType.YES;
    }

    private void onOpenReportDrillDown(OpenReportDrillDownEvent event) {
        Platform.runLater(() -> {
            if (!requireActiveCompany()) return;
            loadFxmlEntry(
                    AppRoute.REPORTS,
                    event.reportType().getTitle(),
                    "/app/vercel/originsd/hisaboerp/features/reports/ReportsView.fxml",
                    (ReportsController c) -> c.initializeContext(
                            context, event.reportType(), event.ledgerId(), event.fromDate(), event.toDate()),
                    () -> context.getShortcutRegistry().clearScreenBindings()
            ).ifPresent(navigationManager::push);
        });
    }

    private void onOpenVoucherForAlter(OpenVoucherForAlterEvent event) {
        Platform.runLater(() -> {
            if (!requireActiveCompany()) return;
            context.createVoucherService()
                    .flatMap(s -> s.findById(event.voucherId()))
                    .ifPresent(voucher -> {
                        AppRoute route = AppRoute.forVoucherType(voucher.voucherTypeCode());
                        String seg = voucher.voucherTypeCode().getDisplayName() + " #" + voucher.voucherNumber();
                        loadFxmlEntry(
                                route,
                                seg,
                                "/app/vercel/originsd/hisaboerp/features/vouchers/VoucherShell.fxml",
                                (VoucherShellController c) -> {
                                    c.initializeContext(context, voucher.voucherTypeCode());
                                    c.loadVoucherForAlter(voucher.id());
                                },
                                null
                        ).ifPresent(navigationManager::push);
                    });
        });
    }

    private void autoOpenLastCompany() {
        String lastCode = context.getConfigService().getLastCompanyCode();
        var companies = context.getCompanyService().discoverCompanies();
        if (companies.isEmpty()) return;
        var target = companies.stream()
                .filter(c -> c.companyCode().equals(lastCode))
                .findFirst()
                .orElse(companies.getFirst());
        try {
            context.getCompanyService().openCompany(target.companyDirectory());
        } catch (Exception ignored) {
            // Leave user on Overview if database cannot be opened
        }
    }

    private void onActiveCompanyChanged(ActiveCompanyChangedEvent event) {
        Platform.runLater(() -> {
            CompanyProfile company = event.activeCompany();
            boolean hasCompany = company != null;
            updateCompanyScopedControlsState(hasCompany);
            if (!hasCompany) {
                FinancialYear fy = FinancialYear.forDate(LocalDate.now());
                btnCompanyFyPill.setText("No Company Selected  •  " + fy.getLabel());
                lblSelectedCompanyName.setText("No Company Open (Press F1 or Alt+F3)");
                navigationManager.setCompanySuffix("");
            } else {
                FinancialYear fy = FinancialYear.forDate(company.financialYearStart());
                btnCompanyFyPill.setText(company.name() + " (" + company.companyCode() + ")  •  " + fy.getLabel());
                lblSelectedCompanyName.setText(company.name() + " [" + company.companyCode() + "]");
                lblCurrentPeriod.setText(fy.formatPeriod());
                navigationManager.setCompanySuffix(company.name());
                applyCompanyFeatures(CompanyFeatures.fromProfile(company));
            }
            navigationManager.forceResetToOverview();
        });
    }

    private void applyCompanyFeatures(CompanyFeatures f) {
        if (f == null) return;
        setNavVisible(navInventory, f.enableInventory());
        setNavVisible(navBanking, f.enableBankingBrs());
        boolean showStatutory = f.enableGst() || f.enableTds();
        setNavVisible(navGst, showStatutory);
        if (navGst.getGraphic() instanceof javafx.scene.layout.HBox box && box.getChildren().size() >= 2
                && box.getChildren().get(1) instanceof Label lbl) {
            if (f.enableGst() && f.enableTds()) {
                lbl.setText("GST & TDS Returns");
            } else if (f.enableTds()) {
                lbl.setText("TDS Returns");
            } else {
                lbl.setText("GST Returns");
            }
        }
        AppRoute current = navigationManager.getCurrentRoute();
        if ((current == AppRoute.INVENTORY && !f.enableInventory())
                || (current == AppRoute.BANKING && !f.enableBankingBrs())
                || (current == AppRoute.GST_RETURNS && !showStatutory)) {
            navigationManager.forceResetToOverview();
        }
        if (navigationManager.getCurrentController() instanceof ViewLifecycle lifecycle) {
            lifecycle.onShow();
        }
    }

    private static void setNavVisible(Node node, boolean visible) {
        if (node != null) {
            node.setVisible(visible);
            node.setManaged(visible);
        }
    }

    private void updateCompanyScopedControlsState(boolean companyActive) {
        if (companyScopedControls == null) return;
        for (Node control : companyScopedControls) {
            if (control != null) control.setDisable(!companyActive);
        }
        if (!companyActive && txtQuickJump != null) txtQuickJump.clear();
    }

    private boolean requireActiveCompany() {
        if (context != null && context.getActiveSession().isPresent()) {
            return true;
        }
        navigationManager.setCompanySuffix("Select or Create a Company first (F1)");
        return false;
    }

    private void registerGlobalShortcuts() {
        ShortcutRegistry registry = context.getShortcutRegistry();
        registry.registerGlobal(ShortcutKey.of(KeyCode.F1), "Select Company", this::onSelectCompanyAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.F1), "Shut Company", this::onShutCompanyAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F2), "Change Date", this::onChangeDateAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.F2), "Change Period", this::onChangePeriodAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F3), "Switch Company", this::onSwitchCompanyAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.F3), "Company Info", this::onCompanyInfoAction);

        registry.registerGlobal(ShortcutKey.of(KeyCode.F4), "Contra", this::onContraVoucherAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F5), "Payment", this::onPaymentVoucherAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F6), "Receipt", this::onReceiptVoucherAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F7), "Journal", this::onJournalVoucherAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F8), "Sales", this::onSalesVoucherAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F9), "Purchase", this::onPurchaseVoucherAction);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.F8), "Credit Note", this::onCreditNoteAction);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.F9), "Debit Note", this::onDebitNoteAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.F7), "Stock Journal", this::onStockJournalAction);

        registry.registerGlobal(ShortcutKey.of(KeyCode.F11), "Features", this::onFeaturesAction);
        registry.registerGlobal(ShortcutKey.of(KeyCode.F12), "Settings", this::onConfigureAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.P), "Print", this::onPrintAction);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.E), "Export", this::onExportAction);

        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.K), "Quick Jump", this::focusQuickJump);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.B), "Toggle Sidebar", this::onToggleRailAction);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.N), "Toggle Calculator", this::toggleCalculator);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.M), "Return to Workspace", this::returnFromCalculator);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.C), "Quick Create Ledger", this::onQuickCreateLedger);
        registry.registerGlobal(ShortcutKey.of(KeyCode.ESCAPE), "Back / Quit", this::handleEscape);
    }

    private void onQuickCreateLedger() {
        if (!requireActiveCompany()) return;
        Node focusOwner = rootPane.getScene() != null ? rootPane.getScene().getFocusOwner() : workspaceSlot;
        QuickLedgerModal.showAndWait(
                context,
                rootPane.getScene() != null ? rootPane.getScene().getWindow() : null,
                focusOwner
        );
    }

    private void registerNavigationHotkeys() {
        SingleKeyHotkeyHandler hotkeys = context.getSingleKeyHandler();
        hotkeys.clear();
        hotkeys.register('O', this::onOverviewClick);
        hotkeys.register('A', this::onAccountsInfoClick);
        hotkeys.register('I', this::onInventoryInfoClick);
        hotkeys.register('G', this::onGstClick);
        hotkeys.register('R', this::onReportsClick);
        hotkeys.register('K', this::onBankingClick);
        hotkeys.register('X', this::onImportAction);
    }

    private void focusQuickJump() {
        if (!requireActiveCompany()) return;
        Node currentFocus = rootPane.getScene() != null ? rootPane.getScene().getFocusOwner() : null;
        if (currentFocus != null && currentFocus != txtQuickJump) {
            context.getFocusStack().push(currentFocus);
        }
        txtQuickJump.requestFocus();
        txtQuickJump.selectAll();
    }

    @FXML
    private void onQuickJumpAction() {
        if (!requireActiveCompany()) {
            txtQuickJump.clear();
            return;
        }
        String query = txtQuickJump.getText() == null ? "" : txtQuickJump.getText().trim().toLowerCase();
        if (query.isEmpty()) return;

        if (query.contains("sale")) onSalesVoucherAction();
        else if (query.contains("purch")) onPurchaseVoucherAction();
        else if (query.contains("pay")) onPaymentVoucherAction();
        else if (query.contains("rec")) onReceiptVoucherAction();
        else if (query.contains("con")) onContraVoucherAction();
        else if (query.contains("jour") && query.contains("stock")) onStockJournalAction();
        else if (query.contains("jour")) onJournalVoucherAction();
        else if (query.contains("acc") || query.contains("ledg")) onAccountsInfoClick();
        else if (query.contains("inv") || query.contains("stock")) onInventoryInfoClick();
        else if (query.contains("gst")) onGstClick();
        else if (query.contains("rep") || query.contains("bal") || query.contains("trial")) onReportsClick();
        else if (query.contains("bank") || query.contains("brs")) onBankingClick();
        else if (query.contains("comp") || query.contains("back")) onCompanyInfoAction();
        else showPlaceholderView(AppRoute.SEARCH, "Search: " + txtQuickJump.getText().trim(), "Quick Jump results will appear here.");
        txtQuickJump.clear();
    }

    @FXML
    private void onToggleRailAction() {
        railCollapsed = !railCollapsed;
        double targetWidth = railCollapsed ? 56 : 240;
        navRail.setPrefWidth(targetWidth);
        navRail.setMaxWidth(targetWidth);
        for (Label sec : navSectionLabels) {
            sec.setVisible(!railCollapsed);
            sec.setManaged(!railCollapsed);
        }
        for (Button btn : navButtons) {
            if (btn.getGraphic() instanceof javafx.scene.layout.HBox box && box.getChildren().size() >= 3) {
                box.getChildren().get(1).setVisible(!railCollapsed);
                box.getChildren().get(1).setManaged(!railCollapsed);
                box.getChildren().get(2).setVisible(!railCollapsed);
                box.getChildren().get(2).setManaged(!railCollapsed);
            }
        }
    }

    public void toggleCalculator() {
        boolean opening = !calculatorPanel.isVisible();
        if (opening) {
            Node currentFocus = rootPane.getScene() != null ? rootPane.getScene().getFocusOwner() : null;
            if (currentFocus != null && currentFocus != txtCalculatorInput) {
                context.getFocusStack().push(currentFocus);
            }
            calculatorPanel.setVisible(true);
            calculatorPanel.setManaged(true);
            Platform.runLater(() -> txtCalculatorInput.requestFocus());
        } else {
            returnFromCalculator();
        }
    }

    public void returnFromCalculator() {
        calculatorPanel.setVisible(false);
        calculatorPanel.setManaged(false);
        FocusStack focusStack = context.getFocusStack();
        if (!focusStack.popAndRestore()) {
            workspaceSlot.requestFocus();
        }
    }

    @FXML
    private void onEvaluateCalculator() {
        String expr = txtCalculatorInput.getText();
        if (expr == null || expr.isBlank()) return;
        try {
            BigDecimal result = CalculatorEvaluator.evaluate(expr);
            txtCalculatorHistory.appendText(expr.trim() + " = " + IndianCurrencyFormatter.format(result) + "\n");
            txtCalculatorInput.clear();
        } catch (RuntimeException ex) {
            txtCalculatorHistory.appendText(expr.trim() + " -> Error: " + ex.getMessage() + "\n");
        }
    }

    @FXML
    private void onClearCalculator() {
        txtCalculatorHistory.clear();
        txtCalculatorInput.clear();
        txtCalculatorInput.requestFocus();
    }

    private void handleEscape() {
        if (calculatorPanel.isVisible()) {
            returnFromCalculator();
            return;
        }
        if (txtQuickJump.isFocused()) {
            txtQuickJump.clear();
            context.getFocusStack().popAndRestore();
            return;
        }
        if (navigationManager.getCurrentController() instanceof ViewLifecycle lifecycle
                && lifecycle.handleEscapeAction()) {
            return;
        }
        if (navigationManager.canGoBack()) {
            navigationManager.goBack();
            return;
        }
        confirmExit();
    }

    private void confirmExit() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Exit HisaboERP?", ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Exit HisaboERP");
        confirm.setHeaderText(null);
        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.YES) {
            Platform.exit();
        }
    }

    @FXML
    private void onToggleThemeAction() {
        Theme next = context.getThemeManager().toggleTheme();
        updateThemeButtonLabel(next);
    }

    private void updateThemeButtonLabel(Theme theme) {
        btnThemeToggle.setText(theme.getDisplayName());
    }

    private void setActiveNavButton(Button active) {
        for (Button btn : navButtons) {
            btn.getStyleClass().remove("nav-item-active");
        }
        if (active != null && !active.getStyleClass().contains("nav-item-active")) {
            active.getStyleClass().add("nav-item-active");
        }
    }

    private void showPlaceholderView(AppRoute route, String title, String description) {
        VBox box = new VBox(8);
        box.setStyle("-fx-padding: 16;");
        VBox card = new VBox(8);
        card.getStyleClass().add("surface-card");
        Label heading = new Label(title);
        heading.setStyle("-fx-font-size: 15px; -fx-font-weight: bold;");
        Label body = new Label(description);
        body.getStyleClass().add("secondary-text");
        card.getChildren().addAll(heading, body);
        box.getChildren().add(card);

        navigationManager.navigateToRoot(new NavigationEntry(
                route, title, box, null,
                () -> context.getShortcutRegistry().clearScreenBindings(),
                null
        ));
    }

    private <T> Optional<NavigationEntry> loadFxmlEntry(
            AppRoute route,
            String breadcrumbSegment,
            String fxmlResource,
            Consumer<T> controllerInitializer,
            Runnable onActivate
    ) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlResource));
            Parent view = loader.load();
            T controller = loader.getController();
            controllerInitializer.accept(controller);
            return Optional.of(new NavigationEntry(route, breadcrumbSegment, view, controller, onActivate, null));
        } catch (Exception ex) {
            showPlaceholderView(route, breadcrumbSegment, "Failed to load view: " + ex.getMessage());
            return Optional.empty();
        }
    }

    private <T> void navigateToRootFxml(
            AppRoute route,
            String fxmlResource,
            Consumer<T> controllerInitializer
    ) {
        loadFxmlEntry(
                route,
                route.getTitle(),
                fxmlResource,
                controllerInitializer,
                () -> context.getShortcutRegistry().clearScreenBindings()
        ).ifPresent(navigationManager::navigateToRoot);
    }

    @FXML
    private void onOverviewClick() {
        navigationManager.navigateToRoot(new NavigationEntry(
                AppRoute.OVERVIEW,
                "Overview",
                overviewPane,
                null,
                () -> context.getShortcutRegistry().clearScreenBindings(),
                null
        ));
    }

    @FXML private void onAccountsInfoClick() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.ACCOUNTS,
                "/app/vercel/originsd/hisaboerp/features/accounts/AccountsMasterView.fxml",
                (AccountsMasterController c) -> c.initializeContext(context));
    }

    @FXML private void onInventoryInfoClick() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.INVENTORY,
                "/app/vercel/originsd/hisaboerp/features/inventory/InventoryMasterView.fxml",
                (InventoryMasterController c) -> c.initializeContext(context));
    }

    @FXML private void onGstClick() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.GST_RETURNS,
                "/app/vercel/originsd/hisaboerp/features/reports/ReportsView.fxml",
                (ReportsController c) -> c.initializeContext(context, ReportType.GSTR_1));
    }

    @FXML private void onReportsClick() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.REPORTS,
                "/app/vercel/originsd/hisaboerp/features/reports/ReportsView.fxml",
                (ReportsController c) -> c.initializeContext(context, ReportType.TRIAL_BALANCE));
    }

    @FXML private void onBankingClick() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.BANKING,
                "/app/vercel/originsd/hisaboerp/features/banking/BankingView.fxml",
                (BankingController c) -> c.initializeContext(context));
    }

    @FXML private void onSelectCompanyAction() { onCompanyInfoAction(); }

    @FXML private void onShutCompanyAction() {
        if (!requireActiveCompany()) return;
        if (navigationManager.hasActiveUnsavedChanges() && !confirmDiscardUnsavedChanges()) {
            return;
        }
        context.getCompanyService().shutActiveCompany();
    }

    @FXML private void onChangeDateAction() {
        if (!requireActiveCompany()) return;
        Dialog<LocalDate> dialog = new Dialog<>();
        dialog.setTitle("Working Date (F2)");
        dialog.setHeaderText("Select active voucher working date");
        DatePicker picker = new DatePicker(LocalDate.now());
        dialog.getDialogPane().setContent(picker);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(btn -> btn == ButtonType.OK ? picker.getValue() : null);
        context.getThemeManager().applyThemeToScene(dialog.getDialogPane().getScene());
        dialog.showAndWait().ifPresent(date -> {
            lblCurrentDate.setText(date.format(FULL_DATE_FMT));
            lblActiveDateBanner.setText("Date: " + date.format(BANNER_DATE_FMT));
        });
    }

    @FXML private void onChangePeriodAction() {
        if (!requireActiveCompany()) return;
        Dialog<FinancialYear> dialog = new Dialog<>();
        dialog.setTitle("Financial Period (Alt+F2)");
        dialog.setHeaderText("Select Financial Year starting date (April 1)");
        DatePicker picker = new DatePicker(FinancialYear.current().getStartDate());
        dialog.getDialogPane().setContent(picker);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(btn -> btn == ButtonType.OK && picker.getValue() != null
                ? FinancialYear.forDate(picker.getValue()) : null);
        context.getThemeManager().applyThemeToScene(dialog.getDialogPane().getScene());
        dialog.showAndWait().ifPresent(fy -> {
            lblCurrentPeriod.setText(fy.formatPeriod());
            context.getActiveSession().ifPresentOrElse(
                    s -> btnCompanyFyPill.setText(s.getProfile().name() + " (" + s.getProfile().companyCode() + ")  •  " + fy.getLabel()),
                    () -> btnCompanyFyPill.setText("No Company Selected  •  " + fy.getLabel())
            );
        });
    }

    @FXML private void onSwitchCompanyAction() { onCompanyInfoAction(); }

    @FXML private void onCompanyInfoAction() {
        navigateToRootFxml(AppRoute.COMPANY,
                "/app/vercel/originsd/hisaboerp/features/company/CompanyManagementView.fxml",
                (CompanyManagementController c) -> c.initializeContext(context));
    }

    private void openVoucherRoot(VoucherParentType type) {
        if (!requireActiveCompany()) return;
        AppRoute route = AppRoute.forVoucherType(type);
        loadFxmlEntry(
                route,
                route.getTitle(),
                "/app/vercel/originsd/hisaboerp/features/vouchers/VoucherShell.fxml",
                (VoucherShellController c) -> c.initializeContext(context, type),
                null
        ).ifPresent(navigationManager::navigateToRoot);
    }

    @FXML private void onContraVoucherAction() { openVoucherRoot(VoucherParentType.CONTRA); }
    @FXML private void onPaymentVoucherAction() { openVoucherRoot(VoucherParentType.PAYMENT); }
    @FXML private void onReceiptVoucherAction() { openVoucherRoot(VoucherParentType.RECEIPT); }
    @FXML private void onJournalVoucherAction() { openVoucherRoot(VoucherParentType.JOURNAL); }
    @FXML private void onSalesVoucherAction() { openVoucherRoot(VoucherParentType.SALES); }
    @FXML private void onPurchaseVoucherAction() { openVoucherRoot(VoucherParentType.PURCHASE); }
    @FXML private void onCreditNoteAction() { openVoucherRoot(VoucherParentType.CREDIT_NOTE); }
    @FXML private void onDebitNoteAction() { openVoucherRoot(VoucherParentType.DEBIT_NOTE); }
    private void onStockJournalAction() { openVoucherRoot(VoucherParentType.STOCK_JOURNAL); }

    @FXML private void onFeaturesAction() {
        if (!requireActiveCompany()) return;
        CompanyFeaturesModal.showAndWait(
                context,
                rootPane.getScene() != null ? rootPane.getScene().getWindow() : null
        );
    }

    @FXML private void onConfigureAction() {
        navigateToRootFxml(AppRoute.SETTINGS,
                "/app/vercel/originsd/hisaboerp/features/company/SettingsView.fxml",
                (SettingsController c) -> {
                    c.initializeContext(context);
                    lblStatusDataPath.setText("Data: " + context.getDefaultDataDirectory());
                });
    }

    @FXML private void onCheckUpdatesAction() {
        UpdateDialog.showAndWait(
                context,
                rootPane.getScene() != null ? rootPane.getScene().getWindow() : null
        );
    }

    @FXML private void onPrintAction() {
        if (!requireActiveCompany()) return;
        onReportsClick();
    }

    @FXML private void onExportAction() { onImportAction(); }

    @FXML private void onImportAction() {
        if (!requireActiveCompany()) return;
        navigateToRootFxml(AppRoute.DATA_EXCHANGE,
                "/app/vercel/originsd/hisaboerp/features/io/DataExchangeView.fxml",
                (DataExchangeController c) -> c.initializeContext(context));
    }
}

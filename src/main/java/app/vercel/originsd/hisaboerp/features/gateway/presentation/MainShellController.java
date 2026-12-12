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
import app.vercel.originsd.hisaboerp.core.theme.Theme;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.AccountsMasterController;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.QuickLedgerModal;
import app.vercel.originsd.hisaboerp.features.banking.presentation.BankingController;
import app.vercel.originsd.hisaboerp.features.company.domain.ActiveCompanyChangedEvent;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.presentation.CompanyFeaturesModal;
import app.vercel.originsd.hisaboerp.features.company.presentation.CompanyManagementController;
import app.vercel.originsd.hisaboerp.features.company.presentation.SettingsController;
import app.vercel.originsd.hisaboerp.features.inventory.presentation.InventoryMasterController;
import app.vercel.originsd.hisaboerp.features.io.presentation.DataExchangeController;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.reports.presentation.ReportsController;
import app.vercel.originsd.hisaboerp.features.updates.presentation.UpdateDialog;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.OpenVoucherForAlterEvent;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherShellController;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Controller for the original 4-zone HisaboERP desktop shell:
 * Top Command Header, Collapsible Left Navigation Rail (Ctrl+B),
 * Center Tabbed Workspace (Ctrl+Tab), and Bottom Contextual Shortcut & Calculator Dock (Ctrl+N).
 */
public class MainShellController {

    private static final DateTimeFormatter BANNER_DATE_FMT = DateTimeFormatter.ofPattern("d-MMM-yyyy");
    private static final DateTimeFormatter FULL_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d-MMM-yyyy");

    @FXML private BorderPane rootPane;
    @FXML private Button btnCompanyFyPill;
    @FXML private TextField txtQuickJump;
    @FXML private Button btnPrint;
    @FXML private Button btnExport;
    @FXML private Button btnImport;
    @FXML private Button btnFeatures;
    @FXML private Button btnThemeToggle;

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
    @FXML private TabPane workspaceTabPane;
    @FXML private Tab tabOverview;

    @FXML private Label lblSelectedCompanyName;
    @FXML private Label lblCurrentPeriod;
    @FXML private Label lblCurrentDate;

    @FXML private VBox calculatorPanel;
    @FXML private TextArea txtCalculatorHistory;
    @FXML private TextField txtCalculatorInput;
    @FXML private Label lblStatusDataPath;
    @FXML private Label lblFooterBrand;

    private ApplicationContext context;
    private List<Button> navButtons;
    private List<Label> navSectionLabels;
    private List<Node> companyScopedControls;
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
        updateCompanyScopedControlsState(false);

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
        workspaceTabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null && newTab.getUserData() instanceof VoucherShellController vchController) {
                vchController.activateScreenShortcuts();
            } else {
                context.getShortcutRegistry().clearScreenBindings();
            }
        });
        context.getEventBus().subscribe(ActiveCompanyChangedEvent.class, this::onActiveCompanyChanged);
        context.getEventBus().subscribe(OpenVoucherForAlterEvent.class, this::onOpenVoucherForAlter);
        autoOpenLastCompany();
        Platform.runLater(() -> rootPane.requestFocus());
    }

    private void onOpenVoucherForAlter(OpenVoucherForAlterEvent event) {
        Platform.runLater(() -> {
            if (!requireActiveCompany()) {
                return;
            }
            context.createVoucherService()
                    .flatMap(s -> s.findById(event.voucherId()))
                    .ifPresent(voucher -> {
                        openVoucherTab(voucher.voucherTypeCode(), null);
                        String tabTitle = voucher.voucherTypeCode().getDisplayName() + " (" + voucher.voucherTypeCode().getShortcut() + ")";
                        for (Tab tab : workspaceTabPane.getTabs()) {
                            if (tabTitle.equals(tab.getText()) && tab.getUserData() instanceof VoucherShellController c) {
                                c.loadVoucherForAlter(voucher.id());
                                break;
                            }
                        }
                    });
        });
    }

    private void autoOpenLastCompany() {
        String lastCode = context.getConfigService().getLastCompanyCode();
        java.util.List<app.vercel.originsd.hisaboerp.features.company.domain.CompanySummary> companies =
                context.getCompanyService().discoverCompanies();
        if (companies.isEmpty()) {
            return;
        }
        app.vercel.originsd.hisaboerp.features.company.domain.CompanySummary target = companies.stream()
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
            workspaceTabPane.getTabs().removeIf(tab ->
                    tab != tabOverview && !"Company & Backup".equals(tab.getText()) && !"Settings".equals(tab.getText()));
            if (!hasCompany) {
                FinancialYear fy = FinancialYear.forDate(LocalDate.now());
                btnCompanyFyPill.setText("No Company Selected  •  " + fy.getLabel());
                lblSelectedCompanyName.setText("No Company Open (Press F1 or Alt+F3)");
                lblBreadcrumb.setText("HisaboERP  /  Overview");
            } else {
                FinancialYear fy = FinancialYear.forDate(company.financialYearStart());
                btnCompanyFyPill.setText(company.name() + " (" + company.companyCode() + ")  •  " + fy.getLabel());
                lblSelectedCompanyName.setText(company.name() + " [" + company.companyCode() + "]");
                lblCurrentPeriod.setText(fy.formatPeriod());
                workspaceTabPane.getSelectionModel().select(tabOverview);
                setActiveNavButton(navOverview);
                lblBreadcrumb.setText("HisaboERP  /  Overview  •  " + company.name());
            }
        });
    }

    private void updateCompanyScopedControlsState(boolean companyActive) {
        if (companyScopedControls == null) {
            return;
        }
        for (Node control : companyScopedControls) {
            if (control != null) {
                control.setDisable(!companyActive);
            }
        }
        if (!companyActive && txtQuickJump != null) {
            txtQuickJump.clear();
        }
    }

    private boolean requireActiveCompany() {
        if (context != null && context.getActiveSession().isPresent()) {
            return true;
        }
        lblBreadcrumb.setText("HisaboERP  /  Select or Create a Company first (F1)");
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
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.TAB), "Next Tab", this::selectNextWorkspaceTab);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.N), "Toggle Calculator", this::toggleCalculator);
        registry.registerGlobal(ShortcutKey.ctrl(KeyCode.M), "Return to Workspace", this::returnFromCalculator);
        registry.registerGlobal(ShortcutKey.alt(KeyCode.C), "Quick Create Ledger", this::onQuickCreateLedger);
        registry.registerGlobal(ShortcutKey.of(KeyCode.ESCAPE), "Back / Quit", this::handleEscape);
    }

    private void onQuickCreateLedger() {
        if (!requireActiveCompany()) {
            return;
        }
        Node focusOwner = rootPane.getScene() != null ? rootPane.getScene().getFocusOwner() : workspaceTabPane;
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
        if (!requireActiveCompany()) {
            return;
        }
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
        if (query.isEmpty()) {
            return;
        }
        if (query.contains("sale")) onSalesVoucherAction();
        else if (query.contains("purch")) onPurchaseVoucherAction();
        else if (query.contains("pay")) onPaymentVoucherAction();
        else if (query.contains("rec")) onReceiptVoucherAction();
        else if (query.contains("con")) onContraVoucherAction();
        else if (query.contains("jour")) onJournalVoucherAction();
        else if (query.contains("acc") || query.contains("ledg")) onAccountsInfoClick();
        else if (query.contains("inv") || query.contains("stock")) onInventoryInfoClick();
        else if (query.contains("gst")) onGstClick();
        else if (query.contains("rep") || query.contains("bal") || query.contains("trial")) onReportsClick();
        else if (query.contains("bank") || query.contains("brs")) onBankingClick();
        else if (query.contains("comp") || query.contains("back")) onCompanyInfoAction();
        else openPlaceholderTab("Search: " + txtQuickJump.getText().trim(), "Quick Jump results will appear here.");
        txtQuickJump.clear();
    }

    @FXML
    private void onToggleRailAction() {
        railCollapsed = !railCollapsed;
        double targetWidth = railCollapsed ? 56 : 220;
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

    private void selectNextWorkspaceTab() {
        int count = workspaceTabPane.getTabs().size();
        if (count > 1) {
            int next = (workspaceTabPane.getSelectionModel().getSelectedIndex() + 1) % count;
            workspaceTabPane.getSelectionModel().select(next);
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
            workspaceTabPane.requestFocus();
        }
    }

    @FXML
    private void onEvaluateCalculator() {
        String expr = txtCalculatorInput.getText();
        if (expr == null || expr.isBlank()) {
            return;
        }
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
        Tab selected = workspaceTabPane.getSelectionModel().getSelectedItem();
        if (selected != null && selected != tabOverview && selected.isClosable()) {
            workspaceTabPane.getTabs().remove(selected);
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

    private void openPlaceholderTab(String title, String description) {
        for (Tab tab : workspaceTabPane.getTabs()) {
            if (title.equals(tab.getText())) {
                workspaceTabPane.getSelectionModel().select(tab);
                lblBreadcrumb.setText("HisaboERP  /  " + title);
                return;
            }
        }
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

        Tab tab = new Tab(title, box);
        tab.setClosable(true);
        workspaceTabPane.getTabs().add(tab);
        workspaceTabPane.getSelectionModel().select(tab);
        lblBreadcrumb.setText("HisaboERP  /  " + title);
    }

    @FXML private void onOverviewClick() {
        setActiveNavButton(navOverview);
        workspaceTabPane.getSelectionModel().select(tabOverview);
        lblBreadcrumb.setText("HisaboERP  /  Overview");
    }

    private <T> void openFxmlTab(String title, String fxmlResource, java.util.function.Consumer<T> controllerInitializer) {
        for (Tab tab : workspaceTabPane.getTabs()) {
            if (title.equals(tab.getText())) {
                workspaceTabPane.getSelectionModel().select(tab);
                lblBreadcrumb.setText("HisaboERP  /  " + title);
                return;
            }
        }
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlResource));
            Parent view = loader.load();
            T controller = loader.getController();
            controllerInitializer.accept(controller);
            Tab tab = new Tab(title, view);
            tab.setUserData(controller);
            tab.setClosable(true);
            workspaceTabPane.getTabs().add(tab);
            workspaceTabPane.getSelectionModel().select(tab);
            lblBreadcrumb.setText("HisaboERP  /  " + title);
        } catch (Exception ex) {
            openPlaceholderTab(title, "Failed to load view: " + ex.getMessage());
        }
    }

    @FXML private void onAccountsInfoClick() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navAccounts);
        openFxmlTab("Accounts & Ledgers",
                "/app/vercel/originsd/hisaboerp/features/accounts/AccountsMasterView.fxml",
                (AccountsMasterController c) -> c.initializeContext(context));
    }

    @FXML private void onInventoryInfoClick() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navInventory);
        openFxmlTab("Inventory & HSN",
                "/app/vercel/originsd/hisaboerp/features/inventory/InventoryMasterView.fxml",
                (InventoryMasterController c) -> c.initializeContext(context));
    }

    @FXML private void onGstClick() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navGst);
        openReportsTab("GST Returns", ReportType.GSTR_1);
    }

    @FXML private void onReportsClick() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navReports);
        openReportsTab("Financial Reports", ReportType.TRIAL_BALANCE);
    }

    private void openReportsTab(String tabTitle, ReportType reportType) {
        if (!requireActiveCompany()) return;
        openFxmlTab(tabTitle,
                "/app/vercel/originsd/hisaboerp/features/reports/ReportsView.fxml",
                (ReportsController c) -> c.initializeContext(context, reportType));
    }

    @FXML private void onBankingClick() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navBanking);
        openFxmlTab("Banking & BRS",
                "/app/vercel/originsd/hisaboerp/features/banking/BankingView.fxml",
                (BankingController c) -> c.initializeContext(context));
    }

    @FXML private void onSelectCompanyAction() { onCompanyInfoAction(); }
    @FXML private void onShutCompanyAction() {
        if (!requireActiveCompany()) return;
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
        setActiveNavButton(navCompanyInfo);
        openFxmlTab("Company & Backup",
                "/app/vercel/originsd/hisaboerp/features/company/CompanyManagementView.fxml",
                (CompanyManagementController c) -> c.initializeContext(context));
    }

    private void openVoucherTab(VoucherParentType type, Button navButton) {
        if (!requireActiveCompany()) return;
        if (navButton != null) {
            setActiveNavButton(navButton);
        }
        String tabTitle = type.getDisplayName() + " (" + type.getShortcut() + ")";
        openFxmlTab(tabTitle,
                "/app/vercel/originsd/hisaboerp/features/vouchers/VoucherShell.fxml",
                (VoucherShellController c) -> c.initializeContext(context, type));
    }

    @FXML private void onContraVoucherAction() { openVoucherTab(VoucherParentType.CONTRA, navContra); }
    @FXML private void onPaymentVoucherAction() { openVoucherTab(VoucherParentType.PAYMENT, navPayment); }
    @FXML private void onReceiptVoucherAction() { openVoucherTab(VoucherParentType.RECEIPT, navReceipt); }
    @FXML private void onJournalVoucherAction() { openVoucherTab(VoucherParentType.JOURNAL, navJournal); }
    @FXML private void onSalesVoucherAction() { openVoucherTab(VoucherParentType.SALES, navSales); }
    @FXML private void onPurchaseVoucherAction() { openVoucherTab(VoucherParentType.PURCHASE, navPurchase); }
    @FXML private void onCreditNoteAction() { openVoucherTab(VoucherParentType.CREDIT_NOTE, null); }
    @FXML private void onDebitNoteAction() { openVoucherTab(VoucherParentType.DEBIT_NOTE, null); }
    private void onStockJournalAction() { openVoucherTab(VoucherParentType.STOCK_JOURNAL, null); }

    @FXML private void onFeaturesAction() {
        if (!requireActiveCompany()) return;
        CompanyFeaturesModal.showAndWait(
                context,
                rootPane.getScene() != null ? rootPane.getScene().getWindow() : null
        );
    }

    @FXML private void onConfigureAction() {
        openFxmlTab("Settings",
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
        openReportsTab("Financial Reports", ReportType.TRIAL_BALANCE);
    }
    @FXML private void onExportAction() { onImportAction(); }
    @FXML private void onImportAction() {
        if (!requireActiveCompany()) return;
        setActiveNavButton(navDataExchange);
        openFxmlTab("XML Migration & Guide",
                "/app/vercel/originsd/hisaboerp/features/io/DataExchangeView.fxml",
                (DataExchangeController c) -> c.initializeContext(context));
    }
}

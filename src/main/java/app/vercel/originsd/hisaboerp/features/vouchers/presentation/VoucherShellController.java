package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutKey;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutRegistry;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.accounts.presentation.QuickLedgerModal;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherPostingOrchestrator;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherConfigRepository;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherStatus;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategy;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateStrategyRegistry;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherFormController.VoucherDraftData;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherFormController.VoucherShellContext;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherFormController.VoucherTotalsSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.presentation.VoucherFormController.VoucherTransferState;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Shared Voucher Shell hosting top voucher header (badge, numbering, F2 date, ref, Ctrl+H mode switch,
 * F12 configure, Alt+C, Alt+P, Ctrl+A), dynamic specialized voucher body via {@link VoucherTemplateFactory},
 * non-blocking slide-out F12 configuration drawer, narration, live totals, and recent vouchers register.
 */
public class VoucherShellController implements ViewLifecycle {

    private static final String CUSTOM_ENTER_KEY = "hisaboerp.customEnterNavigation";
    private static final List<String> ALL_BADGE_CLASSES = List.of(
            "voucher-badge-sales", "voucher-badge-purchase", "voucher-badge-receipt",
            "voucher-badge-payment", "voucher-badge-contra", "voucher-badge-journal",
            "voucher-badge-note", "voucher-badge-stock"
    );

    @FXML private VBox formContainer;
    @FXML private Label lblVoucherBadge;
    @FXML private Label lblVoucherHeader;
    @FXML private Label lblVoucherHint;
    @FXML private Button btnToggleMode;
    @FXML private Button btnConfigure;
    @FXML private Button btnQuickMaster;
    @FXML private Button btnPrintVoucher;
    @FXML private Button btnToggleRecent;

    @FXML private TextField txtVoucherNumber;
    @FXML private Button btnNumberMode;
    @FXML private DatePicker dpVoucherDate;
    @FXML private TextField txtRefNo;
    @FXML private DatePicker dpRefDate;

    @FXML private StackPane bodySlot;
    @FXML private VBox f12Drawer;
    @FXML private Label lblF12Subtitle;
    @FXML private VBox f12OptionsContainer;

    @FXML private Label lblTotalLeft;
    @FXML private Label lblTotalRight;
    @FXML private Label lblDiff;
    @FXML private Label lblExtraSummary;
    @FXML private TextField txtNarration;
    @FXML private Button btnCancelAlter;
    @FXML private Button btnClearForm;
    @FXML private Button btnSaveVoucher;
    @FXML private Label lblStatus;

    @FXML private VBox recentDrawer;
    @FXML private Button btnRefreshRecent;
    @FXML private Button btnCollapseRecent;
    @FXML private Button btnAlterRecent;
    @FXML private Button btnDupRecent;
    @FXML private Button btnCancelRecent;
    @FXML private Button btnPrintRecent;
    @FXML private TableView<Voucher> tblRecent;
    @FXML private TableColumn<Voucher, String> colVchNo;
    @FXML private TableColumn<Voucher, String> colVchType;
    @FXML private TableColumn<Voucher, String> colVchDate;
    @FXML private TableColumn<Voucher, String> colVchAmount;
    @FXML private TableColumn<Voucher, String> colVchStatus;

    private final VoucherTemplateStrategyRegistry strategyRegistry = VoucherTemplateStrategyRegistry.createDefault();
    private final VoucherTemplateFactory templateFactory = new VoucherTemplateFactory();

    private ApplicationContext context;
    private VoucherParentType currentVoucherType = VoucherParentType.PAYMENT;
    private VoucherTemplateStrategy activeStrategy;
    private VoucherTemplateMode activeMode;
    private VoucherFormController activeBodyController;
    private VoucherF12Config activeConfig = VoucherF12Config.defaults();

    private boolean manualNumbering = false;
    private Long editingVoucherId = null;
    private Voucher lastSavedVoucher = null;
    private boolean dirty = false;
    private boolean suppressDirtyTracking = false;

    public void initializeContext(ApplicationContext context, VoucherParentType initialType) {
        this.context = context;
        this.activeConfig = loadCompanyF12Config();

        formContainer.getProperties().put(CUSTOM_ENTER_KEY, Boolean.TRUE);
        dpVoucherDate.setValue(LocalDate.now());
        configureVoucherNumberField();
        configureShellNavigation();
        configureRecentTable();

        setVoucherType(initialType != null ? initialType : VoucherParentType.PAYMENT);
        activateScreenShortcuts();
        installShellTooltips();
    }

    private void installShellTooltips() {
        TooltipHelper.bindDynamicText(lblVoucherHint);
        TooltipHelper.bindDynamicText(lblDiff);
        TooltipHelper.bindDynamicText(lblExtraSummary);
        TooltipHelper.bindDynamicText(lblStatus);
        TooltipHelper.installWithShortcut(btnToggleMode, "Switch Entry Mode", "Ctrl+H",
                "Switch between Item Invoice, Accounting Invoice, Express, or Double-Entry modes");
        TooltipHelper.installWithShortcut(btnConfigure, "Voucher Configuration", "F12",
                "Open per-company options for this voucher screen");
        TooltipHelper.installWithShortcut(btnQuickMaster, "Quick Create Master", "Alt+C",
                "Create a Ledger, Party, Stock Item, Godown, or Unit inline without losing form state");
        TooltipHelper.installWithShortcut(btnPrintVoucher, "Save & Print Preview", "Alt+P",
                "Save voucher and open PDF Print Preview");
        TooltipHelper.installWithShortcut(btnToggleRecent, "Toggle Recent Vouchers Drawer", "Ctrl+L",
                "Show or hide the Recent Vouchers register");
        TooltipHelper.install(btnNumberMode, "Toggle between Auto and Manual voucher numbering");
        TooltipHelper.installOnTextField(txtVoucherNumber, "Voucher Number (Auto-generated unless Manual mode is active)");
        TooltipHelper.install(dpVoucherDate, "Voucher Posting Date (Press F2 to focus)");
        TooltipHelper.installOnTextField(txtRefNo, "External Reference / Cheque / Bill Number");
        TooltipHelper.installOnTextField(txtNarration, "Voucher narration / accounting description");
        TooltipHelper.installWithShortcut(btnSaveVoucher, "Save Voucher", "Ctrl+A",
                "Validate and post voucher atomically to SQLite");
        TooltipHelper.install(btnClearForm, "Reset current voucher draft");
        TooltipHelper.install(btnCancelAlter, "Exit Alter mode and start a fresh voucher");

        TooltipHelper.install(btnRefreshRecent, "Reload recent vouchers from database");
        TooltipHelper.installWithShortcut(btnCollapseRecent, "Hide Recent Vouchers", "Ctrl+L", "Collapse the Recent Vouchers drawer");
        TooltipHelper.installWithShortcut(btnAlterRecent, "Alter Selected Voucher", "Enter", "Load selected voucher for editing");
        TooltipHelper.installWithShortcut(btnDupRecent, "Duplicate Voucher", "Alt+2", "Create a copy of the selected voucher");
        TooltipHelper.installWithShortcut(btnCancelRecent, "Cancel Voucher", "Alt+X", "Mark selected voucher as CANCELLED and reverse its impact");
        TooltipHelper.install(btnPrintRecent, "Open PDF Print Preview for selected voucher");
    }

    private void configureVoucherNumberField() {
        txtVoucherNumber.setEditable(false);
        txtVoucherNumber.setFocusTraversable(false);
        btnNumberMode.setText("Auto");
    }

    private void configureShellNavigation() {
        dpVoucherDate.setOnAction(e -> {
            if (dpVoucherDate.isFocused()) {
                txtRefNo.requestFocus();
            }
        });
        txtRefNo.setOnAction(e -> {
            if (activeBodyController != null) {
                activeBodyController.focusFirstField();
            }
        });
        dpRefDate.setOnAction(e -> {
            if (dpRefDate.isFocused() && activeBodyController != null) {
                activeBodyController.focusFirstField();
            }
        });
        txtRefNo.textProperty().addListener((o, ov, nv) -> markDirtyIfInteractive());
        dpRefDate.valueProperty().addListener((o, ov, nv) -> markDirtyIfInteractive());
        txtNarration.textProperty().addListener((o, ov, nv) -> markDirtyIfInteractive());
        txtNarration.setOnAction(e -> promptAcceptAndSave());
        txtNarration.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.BACK_SPACE
                    && (txtNarration.getText() == null || txtNarration.getText().isEmpty())
                    && activeBodyController != null) {
                activeBodyController.focusLastField();
                event.consume();
            }
        });
    }

    private void configureRecentTable() {
        tblRecent.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableTooltipSupport.enableCellTooltips(tblRecent);
        colVchNo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherNumber()));
        colVchType.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherTypeCode().getDisplayName()));
        colVchDate.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().voucherDate().toString()));
        colVchAmount.setCellValueFactory(c -> new SimpleStringProperty(IndianCurrencyFormatter.format(c.getValue().totalAmount())));
        colVchAmount.getStyleClass().add("money-cell");
        colVchStatus.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().status().name()));

        tblRecent.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tblRecent.getSelectionModel().getSelectedItem() != null) {
                onAlterSelected();
            }
        });
        tblRecent.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && tblRecent.getSelectionModel().getSelectedItem() != null) {
                onAlterSelected();
                event.consume();
            } else if (event.isAltDown() && (event.getCode() == KeyCode.DIGIT2 || event.getCode() == KeyCode.NUMPAD2)) {
                onDuplicateSelected();
                event.consume();
            } else if (event.isAltDown() && event.getCode() == KeyCode.X) {
                onCancelSelected();
                event.consume();
            }
        });
    }

    public void activateScreenShortcuts() {
        if (context == null) return;
        ShortcutRegistry registry = context.getShortcutRegistry();
        registry.clearScreenBindings();
        registry.registerScreen(ShortcutKey.of(KeyCode.F2), "Voucher Date", this::focusVoucherDate);
        registry.registerScreen(ShortcutKey.ctrl(KeyCode.H), "Switch Voucher Mode", this::onToggleModeAction);
        registry.registerScreen(ShortcutKey.of(KeyCode.F12), "Configure Voucher", this::onToggleF12Drawer);
        registry.registerScreen(ShortcutKey.ctrl(KeyCode.A), "Save Voucher", this::onSaveVoucher);
        registry.registerScreen(ShortcutKey.alt(KeyCode.C), "Quick Master", this::onQuickCreateMaster);
        registry.registerScreen(ShortcutKey.alt(KeyCode.P), "Save & Print Preview", this::onPrintVoucher);
        registry.registerScreen(ShortcutKey.alt(KeyCode.J), "Statutory Adjustment", this::onAltJAction);
        registry.registerScreen(ShortcutKey.ctrl(KeyCode.L), "Toggle Recent Vouchers", this::onToggleRecentDrawer);
    }

    @FXML
    private void onToggleRecentDrawer() {
        setRecentDrawerOpen(!recentDrawer.isVisible());
    }

    @FXML
    private void onRefreshRecent() {
        refreshRecentVouchers();
    }

    private void setRecentDrawerOpen(boolean open) {
        if (recentDrawer == null) return;
        recentDrawer.setVisible(open);
        recentDrawer.setManaged(open);
    }

    @Override
    public void onShow() {
        if (activeBodyController != null) {
            boolean prevSuppress = suppressDirtyTracking;
            suppressDirtyTracking = true;
            try {
                activeBodyController.refreshMasters();
                activeBodyController.applyF12Config(activeConfig);
            } finally {
                suppressDirtyTracking = prevSuppress;
            }
        }
        refreshRecentVouchers();
        activateScreenShortcuts();
    }

    @Override
    public boolean hasUnsavedChanges() {
        return dirty;
    }

    @Override
    public boolean handleEscapeAction() {
        return dismissOverlaysIfOpen();
    }

    /**
     * Closes slide-out F12 drawer if open so Esc dismisses overlays before leaving screen.
     */
    public boolean dismissOverlaysIfOpen() {
        if (f12Drawer != null && f12Drawer.isVisible()) {
            onCloseF12Drawer();
            return true;
        }
        return false;
    }

    private void markDirtyIfInteractive() {
        if (!suppressDirtyTracking) {
            dirty = true;
        }
    }

    public void setVoucherType(VoucherParentType type) {
        if (type == null) return;
        this.currentVoucherType = type;
        this.activeStrategy = strategyRegistry.getStrategy(type);
        this.activeConfig = loadCompanyF12Config();

        suppressDirtyTracking = true;
        try {
            applyHeaderThemeAndMetadata();
            VoucherTemplateMode initialMode = resolveSupportedOrAvailableMode(activeStrategy.defaultTemplateMode());
            loadBodyTemplate(initialMode, null);
            rebuildF12DrawerOptions();
            refreshRecentVouchers();
            dirty = false;
        } finally {
            suppressDirtyTracking = false;
        }
    }

    private void applyHeaderThemeAndMetadata() {
        lblVoucherHeader.setText(activeStrategy.headerTitle());
        lblVoucherBadge.setText(currentVoucherType.getShortcut());
        lblVoucherBadge.getStyleClass().removeAll(ALL_BADGE_CLASSES);
        lblVoucherBadge.getStyleClass().add(activeStrategy.badgeStyleClass());
        lblVoucherHint.setText(activeStrategy.subtitleHint());

        boolean canSwitch = activeStrategy.supportedModes().size() > 1;
        btnToggleMode.setVisible(canSwitch);
        btnToggleMode.setManaged(canSwitch);
    }

    private CompanyFeatures activeFeatures() {
        return context != null
                ? context.getActiveSession().map(s -> CompanyFeatures.fromProfile(s.getProfile())).orElse(CompanyFeatures.defaults())
                : CompanyFeatures.defaults();
    }

    private VoucherTemplateMode resolveSupportedOrAvailableMode(VoucherTemplateMode requested) {
        if (requested == VoucherTemplateMode.ITEM_INVOICE && !activeFeatures().enableInventory()) {
            requested = VoucherTemplateMode.ACCOUNTING_INVOICE;
        }
        if (getClass().getResource(requested.getFxmlResourcePath()) != null) {
            return requested;
        }
        return VoucherTemplateMode.DOUBLE_ENTRY;
    }

    private void loadBodyTemplate(VoucherTemplateMode mode, VoucherTransferState transferState) {
        VoucherTemplateMode resolved = resolveSupportedOrAvailableMode(mode);
        if (resolved != mode) {
            lblStatus.setText(mode.getDisplayName() + " template pending next step; opened in Double-Entry Mode.");
        }
        this.activeMode = resolved;
        btnToggleMode.setText(activeMode.getDisplayName() + " (Ctrl+H)");
        setRecentDrawerOpen(resolved != VoucherTemplateMode.ITEM_INVOICE);

        VoucherTemplateFactory.LoadedTemplate loaded = templateFactory.load(resolved);
        this.activeBodyController = loaded.controller();
        bodySlot.getChildren().setAll(loaded.root());

        VoucherShellContext shellContext = new VoucherShellContext(
                context,
                activeStrategy,
                () -> activeConfig,
                () -> dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now(),
                () -> txtVoucherNumber.getText(),
                () -> txtRefNo.getText(),
                () -> editingVoucherId,
                this::getWindow,
                this::refreshTotalsDisplay,
                msg -> lblStatus.setText(msg == null ? "" : msg),
                () -> Platform.runLater(() -> txtNarration.requestFocus()),
                () -> Platform.runLater(() -> txtRefNo.requestFocus()),
                this::handleQuickCreateForNode
        );
        activeBodyController.initializeForm(shellContext);
        if (transferState != null) {
            activeBodyController.hydrateFromTransfer(transferState);
        }
        refreshTotalsDisplay();
    }

    @FXML
    private void onToggleModeAction() {
        if (activeStrategy.supportedModes().size() <= 1) {
            lblStatus.setText(currentVoucherType.getDisplayName() + " supports " + activeMode.getDisplayName() + " only.");
            return;
        }
        VoucherTemplateMode next = activeStrategy.nextMode(activeMode);
        VoucherTransferState preserved = activeBodyController != null
                ? activeBodyController.extractTransferState()
                : VoucherTransferState.empty();

        loadBodyTemplate(next, preserved);
        lblStatus.setText("Switched to " + activeMode.getDisplayName() + ".");
        if (activeBodyController != null) {
            activeBodyController.focusFirstField();
        }
    }

    @FXML
    private void onToggleF12Drawer() {
        boolean opening = !f12Drawer.isVisible();
        if (opening) {
            rebuildF12DrawerOptions();
            f12Drawer.setVisible(true);
            f12Drawer.setManaged(true);
            f12Drawer.setTranslateX(265);
            TranslateTransition slide = new TranslateTransition(Duration.millis(170), f12Drawer);
            slide.setToX(0);
            slide.play();
        } else {
            onCloseF12Drawer();
        }
    }

    @FXML
    private void onCloseF12Drawer() {
        f12Drawer.setVisible(false);
        f12Drawer.setManaged(false);
        if (activeBodyController != null) {
            activeBodyController.focusFirstField();
        }
    }

    private void rebuildF12DrawerOptions() {
        f12OptionsContainer.getChildren().clear();
        lblF12Subtitle.setText(activeStrategy.headerTitle() + " Settings");
        List<String> toggles = activeStrategy.relevantF12Toggles();

        for (String key : toggles) {
            CheckBox cb = buildF12Checkbox(key);
            if (cb != null) {
                f12OptionsContainer.getChildren().add(cb);
            }
        }
    }

    private CheckBox buildF12Checkbox(String key) {
        return switch (key) {
            case VoucherTemplateStrategyRegistry.F12_SIDE_LABELS -> {
                CheckBox cb = new CheckBox("Use By / To instead of Dr / Cr");
                cb.setSelected(activeConfig.sideLabelStyle() == SideLabelStyle.BY_TO);
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(activeConfig.withSideLabelStyle(nv ? SideLabelStyle.BY_TO : SideLabelStyle.DR_CR)));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_SHOW_DISCOUNT -> {
                CheckBox cb = new CheckBox("Show Discount % Column");
                cb.setSelected(activeConfig.showDiscountColumn());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), nv, activeConfig.showGodownColumn(),
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), activeConfig.showCostCentre(),
                                activeConfig.enableCashDenomination(), activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_SHOW_GODOWN -> {
                CheckBox cb = new CheckBox("Show Godown Column");
                cb.setSelected(activeConfig.showGodownColumn());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), nv,
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), activeConfig.showCostCentre(),
                                activeConfig.enableCashDenomination(), activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_BILL_BY_BILL -> {
                CheckBox cb = new CheckBox("Enable Bill-by-Bill Tracking");
                cb.setSelected(activeConfig.enableBillByBill());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), activeConfig.showGodownColumn(),
                                nv, activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), activeConfig.showCostCentre(),
                                activeConfig.enableCashDenomination(), activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_ALLOW_CASH_BANK_JOURNAL -> {
                CheckBox cb = new CheckBox("Allow Cash/Bank in Journal");
                cb.setSelected(activeConfig.allowCashBankInJournal());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(activeConfig.withAllowCashBankInJournal(nv)));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_BUYER_DISPATCH -> {
                CheckBox cb = new CheckBox("Show Buyer / Dispatch Details");
                cb.setSelected(activeConfig.showBuyerDispatchDetails());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), activeConfig.showGodownColumn(),
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                nv, activeConfig.showCostCentre(),
                                activeConfig.enableCashDenomination(), activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_COST_CENTRE -> {
                CheckBox cb = new CheckBox("Show Cost Centre Column");
                cb.setSelected(activeConfig.showCostCentre());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), activeConfig.showGodownColumn(),
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), nv,
                                activeConfig.enableCashDenomination(), activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_CASH_DENOMINATION -> {
                CheckBox cb = new CheckBox("Cash Denomination Breakdown");
                cb.setSelected(activeConfig.enableCashDenomination());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), activeConfig.showGodownColumn(),
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), activeConfig.showCostCentre(),
                                nv, activeConfig.printImmediatelyAfterSave()
                        )));
                yield cb;
            }
            case VoucherTemplateStrategyRegistry.F12_PRINT_AFTER_SAVE -> {
                CheckBox cb = new CheckBox("Print Preview After Save");
                cb.setSelected(activeConfig.printImmediatelyAfterSave());
                cb.selectedProperty().addListener((o, ov, nv) ->
                        updateAndPersistConfig(new VoucherF12Config(
                                activeConfig.sideLabelStyle(), activeConfig.showDiscountColumn(), activeConfig.showGodownColumn(),
                                activeConfig.enableBillByBill(), activeConfig.allowCashBankInJournal(),
                                activeConfig.showBuyerDispatchDetails(), activeConfig.showCostCentre(),
                                activeConfig.enableCashDenomination(), nv
                        )));
                yield cb;
            }
            default -> null;
        };
    }

    private void updateAndPersistConfig(VoucherF12Config updated) {
        this.activeConfig = updated;
        context.createVoucherConfigRepository().ifPresent(repo -> repo.saveConfig(updated));
        context.getConfigService().setVoucherSideLabelStyle(updated.sideLabelStyle());
        if (activeBodyController != null) {
            activeBodyController.applyF12Config(updated);
        }
        refreshTotalsDisplay();
    }

    private VoucherF12Config loadCompanyF12Config() {
        return context.createVoucherConfigRepository()
                .map(VoucherConfigRepository::loadConfig)
                .orElse(VoucherF12Config.defaults());
    }

    @FXML
    private void onToggleNumberMode() {
        manualNumbering = !manualNumbering;
        txtVoucherNumber.setEditable(manualNumbering);
        txtVoucherNumber.setFocusTraversable(manualNumbering);
        btnNumberMode.setText(manualNumbering ? "Manual" : "Auto");
        if (!manualNumbering && editingVoucherId == null) {
            txtVoucherNumber.clear();
            txtVoucherNumber.setPromptText("(Auto)");
        } else {
            txtVoucherNumber.requestFocus();
        }
    }

    private void focusVoucherDate() {
        Platform.runLater(() -> {
            dpVoucherDate.requestFocus();
            dpVoucherDate.show();
        });
    }

    private void onAltJAction() {
        if (activeBodyController != null) {
            activeBodyController.handleAltJAction();
        }
    }

    @FXML
    private void onQuickCreateMaster() {
        Node focusOwner = formContainer.getScene() != null ? formContainer.getScene().getFocusOwner() : formContainer;
        handleQuickCreateForNode(focusOwner);
    }

    private void handleQuickCreateForNode(Node target) {
        if (activeBodyController != null && activeBodyController.handleAltCAction(target)) {
            return;
        }
        Optional<Ledger> created = QuickLedgerModal.showAndWait(context, getWindow(), target);
        created.ifPresent(ledger -> {
            if (activeBodyController != null) {
                activeBodyController.notifyMasterCreated(ledger);
            }
            lblStatus.setText("Created ledger '" + ledger.name() + "'.");
        });
    }

    private void refreshTotalsDisplay() {
        if (activeBodyController == null) return;
        VoucherTotalsSummary summary = activeBodyController.computeTotals();
        lblTotalLeft.setText(summary.leftLabel());
        lblTotalRight.setText(summary.rightLabel());
        lblDiff.setText(summary.statusText());
        lblExtraSummary.setText(summary.extraSummaryText() == null ? "" : summary.extraSummaryText());
        markDirtyIfInteractive();
    }

    private void promptAcceptAndSave() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Accept and Save this voucher?", ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Accept Voucher");
        confirm.setHeaderText(activeStrategy.headerTitle());
        if (formContainer.getScene() != null && formContainer.getScene().getWindow() != null) {
            confirm.initOwner(formContainer.getScene().getWindow());
            confirm.getDialogPane().getStylesheets().addAll(formContainer.getScene().getStylesheets());
        }
        Button yesBtn = (Button) confirm.getDialogPane().lookupButton(ButtonType.YES);
        if (yesBtn != null) yesBtn.setDefaultButton(true);
        confirm.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.YES) {
                onSaveVoucher();
            }
        });
    }

    @FXML
    private void onSaveVoucher() {
        saveVoucherInternal(activeConfig.printImmediatelyAfterSave());
    }

    @FXML
    private void onPrintVoucher() {
        if (activeBodyController != null) {
            VoucherTotalsSummary summary = activeBodyController.computeTotals();
            if (!summary.balanced() && lastSavedVoucher != null) {
                VoucherPrintPreviewDialog.showAndWait(context, getWindow(), formContainer, lastSavedVoucher);
                return;
            }
        }
        saveVoucherInternal(true);
    }

    private void saveVoucherInternal(boolean openPrintPreview) {
        Optional<VoucherPostingOrchestrator> orchOpt = context.createVoucherPostingOrchestrator();
        if (orchOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1).");
            return;
        }
        if (activeBodyController == null) return;

        try {
            VoucherDraftData data = activeBodyController.collectDraftData();
            LocalDate vDate = dpVoucherDate.getValue() != null ? dpVoucherDate.getValue() : LocalDate.now();
            String vNo = manualNumbering && txtVoucherNumber.getText() != null && !txtVoucherNumber.getText().isBlank()
                    ? txtVoucherNumber.getText().trim() : null;
            String refNo = (txtRefNo.getText() != null && !txtRefNo.getText().isBlank())
                    ? txtRefNo.getText().trim()
                    : data.overrideReferenceNo();
            LocalDate refDate = dpRefDate.getValue() != null ? dpRefDate.getValue() : data.overrideReferenceDate();

            Voucher draft = new Voucher(
                    editingVoucherId != null ? editingVoucherId : 0L,
                    vNo,
                    0L,
                    currentVoucherType,
                    vDate,
                    vDate,
                    refNo,
                    refDate,
                    data.partyLedgerId(),
                    data.partyLedgerName(),
                    txtNarration.getText(),
                    MoneyUtils.ZERO,
                    VoucherStatus.POSTED,
                    false,
                    data.placeOfSupplyStateCode(),
                    data.entries(),
                    data.inventoryEntries(),
                    activeBodyController.getMode(),
                    data.originalInvoiceNo(),
                    data.originalInvoiceDate(),
                    data.noteReason(),
                    data.statutoryAdjustmentReason(),
                    data.dispatchDetails(),
                    data.itemLines(),
                    data.billAllocations(),
                    data.bankAllocations()
            );

            Voucher saved;
            if (editingVoucherId != null) {
                saved = orchOpt.get().update(editingVoucherId, draft);
                onCancelAlter();
                lblStatus.setText("Updated " + saved.voucherTypeCode().getDisplayName()
                        + " #" + saved.voucherNumber() + " for ₹ " + IndianCurrencyFormatter.format(saved.totalAmount()));
            } else {
                saved = orchOpt.get().post(draft);
                onClearForm();
                lblStatus.setText("Saved " + saved.voucherTypeCode().getDisplayName()
                        + " #" + saved.voucherNumber() + " for ₹ " + IndianCurrencyFormatter.format(saved.totalAmount()));
                activeBodyController.focusFirstField();
            }
            this.lastSavedVoucher = saved;
            refreshRecentVouchers();
            if (activeBodyController != null) {
                activeBodyController.refreshMasters();
            }
            if (openPrintPreview) {
                VoucherPrintPreviewDialog.showAndWait(context, getWindow(), formContainer, saved);
            }
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }

    @FXML
    private void onClearForm() {
        suppressDirtyTracking = true;
        try {
            txtRefNo.clear();
            dpRefDate.setValue(null);
            txtNarration.clear();
            if (!manualNumbering) {
                txtVoucherNumber.clear();
            }
            if (activeBodyController != null) {
                activeBodyController.resetForm();
            }
            refreshTotalsDisplay();
            dirty = false;
        } finally {
            suppressDirtyTracking = false;
        }
        lblStatus.setText("Form cleared.");
    }

    @FXML
    private void onCancelAlter() {
        editingVoucherId = null;
        btnCancelAlter.setVisible(false);
        btnCancelAlter.setManaged(false);
        btnSaveVoucher.setText("Save (Ctrl+A)");
        lblVoucherHeader.setText(activeStrategy.headerTitle());
        onClearForm();
    }

    @FXML
    private void onAlterSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to alter.");
            return;
        }
        loadVoucherForAlter(selected.id());
    }

    public void loadVoucherForAlter(long voucherId) {
        context.createVoucherPostingOrchestrator().flatMap(o -> o.findById(voucherId)).ifPresent(v -> {
            suppressDirtyTracking = true;
            try {
                this.currentVoucherType = v.voucherTypeCode();
                this.activeStrategy = strategyRegistry.getStrategy(v.voucherTypeCode());
                this.activeConfig = loadCompanyF12Config();
                applyHeaderThemeAndMetadata();

                boolean wasCancelled = v.status() == VoucherStatus.CANCELLED;
                editingVoucherId = v.id();
                VoucherTemplateMode targetMode = v.entryMode() != null
                        ? v.entryMode()
                        : inferModeForLegacyVoucher(v);
                loadBodyTemplate(targetMode, null);

                lblVoucherHeader.setText((wasCancelled ? "Restore & Alter " : "Alter ")
                        + v.voucherTypeCode().getDisplayName() + " #" + v.voucherNumber());
                txtVoucherNumber.setText(v.voucherNumber());
                btnSaveVoucher.setText(wasCancelled ? "Restore & Save (Ctrl+A)" : "Update (Ctrl+A)");
                btnCancelAlter.setVisible(true);
                btnCancelAlter.setManaged(true);

                dpVoucherDate.setValue(v.voucherDate());
                txtRefNo.setText(v.referenceNo() == null ? "" : v.referenceNo());
                dpRefDate.setValue(v.referenceDate());
                txtNarration.setText(v.narration() == null ? "" : v.narration());

                if (activeBodyController != null) {
                    activeBodyController.hydrateFromVoucher(v);
                }
                this.lastSavedVoucher = v;
                refreshTotalsDisplay();
                dirty = false;
            } finally {
                suppressDirtyTracking = false;
            }
            lblStatus.setText("Editing " + v.voucherTypeCode().getDisplayName() + " #" + v.voucherNumber()
                    + " in " + activeMode.getDisplayName());
        });
    }

    private VoucherTemplateMode inferModeForLegacyVoucher(Voucher v) {
        if (v.voucherTypeCode() == VoucherParentType.JOURNAL) {
            return VoucherTemplateMode.DOUBLE_ENTRY;
        }
        if (v.voucherTypeCode() == VoucherParentType.STOCK_JOURNAL) {
            return VoucherTemplateMode.STOCK_JOURNAL;
        }
        if (v.voucherTypeCode() == VoucherParentType.CONTRA
                || v.voucherTypeCode() == VoucherParentType.PAYMENT
                || v.voucherTypeCode() == VoucherParentType.RECEIPT) {
            return v.entries().size() >= 2 && v.entries().stream()
                    .filter(e -> e.entryType() == (v.voucherTypeCode() == VoucherParentType.PAYMENT
                            ? app.vercel.originsd.hisaboerp.core.accounting.DrCr.CR
                            : app.vercel.originsd.hisaboerp.core.accounting.DrCr.DR))
                    .count() == 1
                    ? VoucherTemplateMode.CASH_BANK_SINGLE_ENTRY
                    : VoucherTemplateMode.DOUBLE_ENTRY;
        }
        if (!v.inventoryEntries().isEmpty()
                || v.itemLines().stream().anyMatch(l -> l.lineKind() == VoucherItemLine.LineKind.ITEM)) {
            return VoucherTemplateMode.ITEM_INVOICE;
        }
        if (!v.itemLines().isEmpty()) {
            return VoucherTemplateMode.ACCOUNTING_INVOICE;
        }
        return VoucherTemplateMode.DOUBLE_ENTRY;
    }

    @FXML
    private void onDuplicateSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to duplicate.");
            return;
        }
        context.createVoucherPostingOrchestrator().ifPresent(orch -> {
            try {
                Voucher dup = orch.duplicate(selected.id(), dpVoucherDate.getValue());
                refreshRecentVouchers();
                lblStatus.setText("Duplicated as #" + dup.voucherNumber() + ".");
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    @FXML
    private void onCancelSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to cancel.");
            return;
        }
        context.createVoucherPostingOrchestrator().ifPresent(orch -> {
            try {
                Voucher cancelled = orch.cancel(selected.id());
                refreshRecentVouchers();
                if (activeBodyController != null) activeBodyController.refreshMasters();
                lblStatus.setText("Cancelled voucher #" + cancelled.voucherNumber() + " (balances reversed).");
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    @FXML
    private void onPrintSelected() {
        Voucher selected = tblRecent.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a voucher from Recent Vouchers to preview/print.");
            return;
        }
        VoucherPrintPreviewDialog.showAndWait(context, getWindow(), tblRecent, selected);
    }

    private void refreshRecentVouchers() {
        context.createVoucherPostingOrchestrator().ifPresent(orch ->
                tblRecent.setItems(FXCollections.observableArrayList(orch.listRecent(50))));
    }

    private Window getWindow() {
        return formContainer.getScene() != null ? formContainer.getScene().getWindow() : null;
    }
}

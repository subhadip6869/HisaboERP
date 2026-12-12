package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine;
import app.vercel.originsd.hisaboerp.core.accounting.BalanceProjectionEngine.StockProjection;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.inventory.domain.Godown;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.UnitOfMeasure;
import app.vercel.originsd.hisaboerp.features.inventory.presentation.QuickInventoryMasterModal;
import app.vercel.originsd.hisaboerp.features.vouchers.application.InventoryMovementMapper;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherF12Config;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherInventoryEntry.MovementType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import javafx.application.Platform;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Dual-pane Stock Journal (Alt+F7) body controller:
 * Left Pane = Source (Consumption / Outward from Godown),
 * Right Pane = Destination (Production / Inward to Godown).
 * Supports godown-to-godown transfers and manufacturing with auto effective unit cost,
 * and writes strictly to inventory movements with zero accounting ledger impact.
 */
public class StockJournalVoucherController implements VoucherFormController {

    @FXML private Label colSrcGodown;
    @FXML private Label colDstGodown;
    @FXML private VBox sourceRowsContainer;
    @FXML private VBox destRowsContainer;
    @FXML private Label lblSourceTotal;
    @FXML private Label lblDestTotal;

    private final List<StockRowSlot> sourceSlots = new ArrayList<>();
    private final List<StockRowSlot> destSlots = new ArrayList<>();
    private final java.util.Map<String, BigDecimal> baseStockCache = new java.util.HashMap<>();

    @FXML private Button btnAutoEffectiveCost;
    private VoucherShellContext shell;
    private List<StockItem> stockItems = List.of();
    private List<Godown> godowns = List.of();
    private List<UnitOfMeasure> units = List.of();

    private static final class StockRowSlot {
        final boolean isSource;
        final VBox wrapper = new VBox(2);
        final HBox lineBox = new HBox(5);
        final ComboBox<StockItem> cmbItem = new ComboBox<>();
        final ComboBox<Godown> cmbGodown = new ComboBox<>();
        final TextField txtQty = new TextField();
        final ComboBox<UnitOfMeasure> cmbUnit = new ComboBox<>();
        final TextField txtRate = new TextField();
        final Label lblAmount = new Label("0.00");
        final Label lblMeta = new Label();
        final Button btnDelete = new Button("×");
        boolean suppressEvents = false;

        StockRowSlot(boolean isSource) {
            this.isSource = isSource;
        }
    }

    @Override
    public VoucherTemplateMode getMode() {
        return VoucherTemplateMode.STOCK_JOURNAL;
    }

    @Override
    public void initializeForm(VoucherShellContext shellContext) {
        this.shell = shellContext;
        TooltipHelper.install(btnAutoEffectiveCost, "Distribute total consumption value across production items");
        TooltipHelper.bindDynamicText(lblSourceTotal);
        TooltipHelper.bindDynamicText(lblDestTotal);
        refreshMasters();
        applyF12Config(shell.configSupplier().get());
        resetForm();
    }

    @Override
    public void applyF12Config(VoucherF12Config config) {
        boolean showGodown = config.showGodownColumn();
        colSrcGodown.setVisible(showGodown);
        colSrcGodown.setManaged(showGodown);
        colDstGodown.setVisible(showGodown);
        colDstGodown.setManaged(showGodown);
        for (StockRowSlot row : sourceSlots) {
            row.cmbGodown.setVisible(showGodown);
            row.cmbGodown.setManaged(showGodown);
        }
        for (StockRowSlot row : destSlots) {
            row.cmbGodown.setVisible(showGodown);
            row.cmbGodown.setManaged(showGodown);
        }
    }

    @Override
    public void refreshMasters() {
        baseStockCache.clear();
        shell.appContext().createInventoryMasterService().ifPresent(inv -> {
            this.stockItems = inv.listActiveItems();
            this.godowns = inv.listGodowns();
            this.units = inv.listUnits();

            refreshRowMasterLists(sourceSlots);
            refreshRowMasterLists(destSlots);
        });
    }

    private void refreshRowMasterLists(List<StockRowSlot> slots) {
        for (StockRowSlot row : slots) {
            StockItem prevI = row.cmbItem.getValue();
            SearchableComboBoxSupport.setItems(row.cmbItem, stockItems);
            if (prevI != null) {
                stockItems.stream().filter(i -> i.id() == prevI.id()).findFirst().ifPresent(row.cmbItem::setValue);
            }
            Godown prevG = row.cmbGodown.getValue();
            SearchableComboBoxSupport.setItems(row.cmbGodown, godowns);
            if (prevG != null) {
                godowns.stream().filter(g -> g.id() == prevG.id()).findFirst().ifPresent(row.cmbGodown::setValue);
            } else if (!godowns.isEmpty()) {
                row.cmbGodown.getSelectionModel().selectFirst();
            }
            UnitOfMeasure prevU = row.cmbUnit.getValue();
            SearchableComboBoxSupport.setItems(row.cmbUnit, units);
            if (prevU != null) {
                units.stream().filter(u -> u.id() == prevU.id()).findFirst().ifPresent(row.cmbUnit::setValue);
            }
        }
    }

    @Override
    public void focusFirstField() {
        if (!sourceSlots.isEmpty()) {
            Platform.runLater(() -> sourceSlots.getFirst().cmbItem.requestFocus());
        }
    }

    @Override
    public void focusLastField() {
        if (!destSlots.isEmpty()) {
            Platform.runLater(() -> destSlots.getLast().txtRate.requestFocus());
        } else {
            focusFirstField();
        }
    }

    @Override
    public void resetForm() {
        baseStockCache.clear();
        sourceRowsContainer.getChildren().clear();
        sourceSlots.clear();
        destRowsContainer.getChildren().clear();
        destSlots.clear();

        appendRow(true, null, null, null, null);
        appendRow(false, null, null, null, null);
        recalculateTotals();
    }

    @Override
    public VoucherTotalsSummary computeTotals() {
        BigDecimal srcAmt = sumSlotAmounts(sourceSlots);
        BigDecimal dstAmt = sumSlotAmounts(destSlots);
        boolean valid = MoneyUtils.isPositive(sumSlotQty(sourceSlots)) || MoneyUtils.isPositive(sumSlotQty(destSlots));
        return new VoucherTotalsSummary(
                srcAmt,
                dstAmt,
                "Consumption: ₹ " + IndianCurrencyFormatter.format(srcAmt),
                "Production: ₹ " + IndianCurrencyFormatter.format(dstAmt),
                valid ? "Stock Movement Ready ✓" : "Enter Source / Dest Items",
                "Zero Accounting Impact",
                valid
        );
    }

    @Override
    public VoucherDraftData collectDraftData() {
        List<VoucherInventoryEntry> movements = new ArrayList<>();
        int lineNo = 1;

        for (StockRowSlot row : sourceSlots) {
            VoucherInventoryEntry e = buildMovement(row, MovementType.OUT, lineNo, false);
            if (e != null) {
                movements.add(e);
                lineNo++;
            }
        }
        for (StockRowSlot row : destSlots) {
            VoucherInventoryEntry e = buildMovement(row, MovementType.IN, lineNo, false);
            if (e != null) {
                movements.add(e);
                lineNo++;
            }
        }
        if (movements.isEmpty()) {
            throw new AccountingValidationException("Stock Journal requires at least one Source or Destination item.");
        }

        return new VoucherDraftData(
                null, null, null,
                null, null, null, null, null,
                null, null,
                List.of(), movements, List.of(), List.of(), List.of()
        );
    }

    @Override
    public void hydrateFromVoucher(Voucher voucher) {
        sourceRowsContainer.getChildren().clear();
        sourceSlots.clear();
        destRowsContainer.getChildren().clear();
        destSlots.clear();

        for (VoucherInventoryEntry inv : voucher.inventoryEntries()) {
            StockItem item = stockItems.stream().filter(i -> i.id() == inv.stockItemId()).findFirst().orElse(null);
            Godown g = inv.godownId() == null ? null
                    : godowns.stream().filter(gd -> gd.id() == inv.godownId()).findFirst().orElse(null);
            appendRow(inv.movementType() == MovementType.OUT, item, g, inv.quantity(), inv.rate());
        }

        if (sourceSlots.isEmpty()) appendRow(true, null, null, null, null);
        if (destSlots.isEmpty()) appendRow(false, null, null, null, null);
        baseStockCache.clear();
        recalculateTotals();
    }

    @Override
    public VoucherTransferState extractTransferState() {
        return VoucherTransferState.empty();
    }

    @Override
    public void hydrateFromTransfer(VoucherTransferState transferState) {
        resetForm();
    }

    @Override
    public boolean handleAltCAction(Node focusOwner) {
        List<StockRowSlot> all = new ArrayList<>(sourceSlots.size() + destSlots.size());
        all.addAll(sourceSlots);
        all.addAll(destSlots);

        for (StockRowSlot row : all) {
            if (isOwnedBy(focusOwner, row.cmbItem)) {
                QuickInventoryMasterModal.showCreateStockItem(shell.appContext(), shell.windowSupplier().get(), row.cmbItem)
                        .ifPresent(created -> {
                            refreshMasters();
                            stockItems.stream().filter(i -> i.id() == created.id()).findFirst().ifPresent(row.cmbItem::setValue);
                        });
                return true;
            }
            if (isOwnedBy(focusOwner, row.cmbGodown)) {
                QuickInventoryMasterModal.showCreateGodown(shell.appContext(), shell.windowSupplier().get(), row.cmbGodown)
                        .ifPresent(created -> {
                            refreshMasters();
                            godowns.stream().filter(g -> g.id() == created.id()).findFirst().ifPresent(row.cmbGodown::setValue);
                        });
                return true;
            }
            if (isOwnedBy(focusOwner, row.cmbUnit)) {
                QuickInventoryMasterModal.showCreateUnit(shell.appContext(), shell.windowSupplier().get(), row.cmbUnit)
                        .ifPresent(created -> {
                            refreshMasters();
                            units.stream().filter(u -> u.id() == created.id()).findFirst().ifPresent(row.cmbUnit::setValue);
                        });
                return true;
            }
        }
        return false;
    }

    @FXML
    private void onAddSourceRow() {
        StockRowSlot row = appendRow(true, null, null, null, null);
        Platform.runLater(() -> row.cmbItem.requestFocus());
    }

    @FXML
    private void onAddDestRow() {
        StockRowSlot row = appendRow(false, null, null, null, null);
        Platform.runLater(() -> row.cmbItem.requestFocus());
    }

    @FXML
    private void onAutoEffectiveCostClick() {
        BigDecimal totalConsumed = sumSlotAmounts(sourceSlots);
        BigDecimal totalProducedQty = sumSlotQty(destSlots);
        if (!MoneyUtils.isPositive(totalConsumed) || !MoneyUtils.isPositive(totalProducedQty)) {
            shell.statusPublisher().accept("Enter positive Consumption values and Produced quantities first.");
            return;
        }
        BigDecimal effectiveRate = InventoryMovementMapper.computeEffectiveProductionRate(totalConsumed, totalProducedQty);
        String rateStr = MoneyUtils.scaleDisplay(effectiveRate).toPlainString();
        for (StockRowSlot row : destSlots) {
            if (row.cmbItem.getValue() != null && MoneyUtils.isPositive(parseDecimal(row.txtQty.getText()))) {
                row.txtRate.setText(rateStr);
            }
        }
        recalculateTotals();
        shell.statusPublisher().accept("Applied effective unit cost: ₹ " + IndianCurrencyFormatter.format(effectiveRate));
    }

    private StockRowSlot appendRow(boolean isSource, StockItem item, Godown godown, BigDecimal qty, BigDecimal rate) {
        StockRowSlot row = new StockRowSlot(isSource);
        row.wrapper.getStyleClass().add("voucher-grid-row");
        row.lineBox.setAlignment(Pos.CENTER_LEFT);

        HBox.setHgrow(row.cmbItem, Priority.ALWAYS);
        row.cmbItem.setMaxWidth(Double.MAX_VALUE);
        row.cmbItem.setPromptText("Stock Item (Alt+C)...");
        SearchableComboBoxSupport.install(row.cmbItem,
                i -> i == null ? "" : i.name() + " [" + MoneyUtils.scaleDisplay(i.currentQty()) + " " + i.unitSymbol() + "]");
        SearchableComboBoxSupport.setItems(row.cmbItem, stockItems);
        if (item != null) row.cmbItem.setValue(item);

        row.cmbGodown.setPrefWidth(84);
        row.cmbGodown.setMinWidth(84);
        SearchableComboBoxSupport.install(row.cmbGodown, g -> g == null ? "" : g.name());
        SearchableComboBoxSupport.setItems(row.cmbGodown, godowns);
        if (godown != null) row.cmbGodown.setValue(godown);
        else if (!godowns.isEmpty()) row.cmbGodown.getSelectionModel().selectFirst();
        boolean showGodown = shell.configSupplier().get().showGodownColumn();
        row.cmbGodown.setVisible(showGodown);
        row.cmbGodown.setManaged(showGodown);

        row.txtQty.setPrefWidth(52);
        row.txtQty.setMinWidth(52);
        row.txtQty.setAlignment(Pos.CENTER_RIGHT);
        row.txtQty.setPromptText("Qty");
        if (qty != null && MoneyUtils.isPositive(qty)) row.txtQty.setText(MoneyUtils.scaleDisplay(qty).toPlainString());

        row.cmbUnit.setPrefWidth(48);
        row.cmbUnit.setMinWidth(48);
        SearchableComboBoxSupport.install(row.cmbUnit, u -> u == null ? "" : u.symbol());
        SearchableComboBoxSupport.setItems(row.cmbUnit, units);
        if (item != null) {
            units.stream().filter(u -> u.id() == item.unitId()).findFirst().ifPresent(row.cmbUnit::setValue);
        }

        row.txtRate.setPrefWidth(68);
        row.txtRate.setMinWidth(68);
        row.txtRate.setAlignment(Pos.CENTER_RIGHT);
        row.txtRate.setPromptText("Rate");
        if (rate != null && MoneyUtils.isPositive(rate)) row.txtRate.setText(MoneyUtils.scaleDisplay(rate).toPlainString());

        row.lblAmount.setPrefWidth(78);
        row.lblAmount.setMinWidth(78);
        row.lblAmount.getStyleClass().add("money-cell");

        row.btnDelete.getStyleClass().add("top-icon-btn");
        row.btnDelete.setPrefWidth(24);
        row.btnDelete.setMinWidth(24);
        row.btnDelete.setFocusTraversable(false);
        row.btnDelete.setOnAction(e -> removeRow(row));

        row.lblMeta.getStyleClass().add("balance-hint-label");

        row.lineBox.getChildren().addAll(
                row.cmbItem, row.cmbGodown, row.txtQty, row.cmbUnit, row.txtRate, row.lblAmount, row.btnDelete
        );
        row.wrapper.getChildren().addAll(row.lineBox, row.lblMeta);

        wireRowEvents(row);
        if (isSource) {
            sourceSlots.add(row);
            sourceRowsContainer.getChildren().add(row.wrapper);
        } else {
            destSlots.add(row);
            destRowsContainer.getChildren().add(row.wrapper);
        }
        return row;
    }

    private void wireRowEvents(StockRowSlot row) {
        row.cmbItem.valueProperty().addListener((obs, oldItem, newItem) -> {
            if (row.suppressEvents || newItem == null) return;
            row.suppressEvents = true;
            try {
                units.stream().filter(u -> u.id() == newItem.unitId()).findFirst().ifPresent(row.cmbUnit::setValue);
                if ((row.txtRate.getText() == null || row.txtRate.getText().isBlank())
                        && MoneyUtils.isPositive(newItem.currentQty()) && MoneyUtils.isPositive(newItem.currentValue())) {
                    BigDecimal avgRate = MoneyUtils.divide(newItem.currentValue(), newItem.currentQty());
                    row.txtRate.setText(MoneyUtils.scaleDisplay(avgRate).toPlainString());
                } else if ((row.txtRate.getText() == null || row.txtRate.getText().isBlank())
                        && MoneyUtils.isPositive(newItem.openingRate())) {
                    row.txtRate.setText(MoneyUtils.scaleDisplay(newItem.openingRate()).toPlainString());
                }
            } finally {
                row.suppressEvents = false;
            }
            recalculateTotals();
        });

        row.txtQty.textProperty().addListener((o, ov, nv) -> recalculateTotals());
        row.txtRate.textProperty().addListener((o, ov, nv) -> recalculateTotals());

        row.cmbItem.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && !row.cmbItem.isShowing()) {
                String text = row.cmbItem.getEditor().getText();
                List<StockRowSlot> sibling = row.isSource ? sourceSlots : destSlots;
                int idx = sibling.indexOf(row);
                if ((text == null || text.isBlank()) && idx > 0) {
                    if (row.isSource && !destSlots.isEmpty()) {
                        destSlots.getFirst().cmbItem.requestFocus();
                    } else {
                        shell.focusNarrationAction().run();
                    }
                } else {
                    row.txtQty.requestFocus();
                }
                event.consume();
            }
        });
        row.txtQty.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                row.txtRate.requestFocus();
                Platform.runLater(() -> row.txtRate.selectAll());
                event.consume();
            }
        });
        row.txtRate.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER) {
                List<StockRowSlot> sibling = row.isSource ? sourceSlots : destSlots;
                int idx = sibling.indexOf(row);
                if (idx + 1 < sibling.size()) {
                    sibling.get(idx + 1).cmbItem.requestFocus();
                } else {
                    StockRowSlot next = appendRow(row.isSource, null, null, null, null);
                    Platform.runLater(() -> next.cmbItem.requestFocus());
                }
                event.consume();
            }
        });
    }

    private void removeRow(StockRowSlot row) {
        List<StockRowSlot> list = row.isSource ? sourceSlots : destSlots;
        VBox container = row.isSource ? sourceRowsContainer : destRowsContainer;
        if (list.size() <= 1) {
            row.cmbItem.setValue(null);
            row.cmbItem.getEditor().clear();
            row.txtQty.clear();
            row.txtRate.clear();
            row.lblAmount.setText("0.00");
            row.lblMeta.setText("");
            recalculateTotals();
            return;
        }
        list.remove(row);
        container.getChildren().remove(row.wrapper);
        recalculateTotals();
    }

    private void recalculateTotals() {
        updatePaneRows(sourceSlots, true);
        updatePaneRows(destSlots, false);

        lblSourceTotal.setText("Consumption: " + MoneyUtils.scaleDisplay(sumSlotQty(sourceSlots))
                + " Qty  |  ₹ " + IndianCurrencyFormatter.format(sumSlotAmounts(sourceSlots)));
        lblDestTotal.setText("Production: " + MoneyUtils.scaleDisplay(sumSlotQty(destSlots))
                + " Qty  |  ₹ " + IndianCurrencyFormatter.format(sumSlotAmounts(destSlots)));
        if (shell != null) {
            shell.notifyTotalsChanged().run();
        }
    }

    private void updatePaneRows(List<StockRowSlot> slots, boolean isSource) {
        java.util.Map<Long, BigDecimal> draftOutByItem = new java.util.HashMap<>();
        for (StockRowSlot r : sourceSlots) {
            StockItem si = r.cmbItem.getValue();
            BigDecimal q = parseDecimal(r.txtQty.getText());
            if (si != null && MoneyUtils.isPositive(q)) {
                draftOutByItem.merge(si.id(), q, MoneyUtils::add);
            }
        }
        for (StockRowSlot row : slots) {
            StockItem item = row.cmbItem.getValue();
            BigDecimal qty = parseDecimal(row.txtQty.getText());
            BigDecimal rate = parseDecimal(row.txtRate.getText());
            BigDecimal amt = MoneyUtils.multiply(qty, rate);
            row.lblAmount.setText(IndianCurrencyFormatter.format(amt));

            if (item == null) {
                row.lblMeta.setText("");
            } else {
                BigDecimal baseAvail = VoucherBalancePreviewHelper.getBaseAvailableStock(
                        shell, baseStockCache, item, null);
                if (isSource) {
                    StockProjection check = BalanceProjectionEngine.projectStock(
                            baseAvail, draftOutByItem.getOrDefault(item.id(), MoneyUtils.ZERO), MoneyUtils.ZERO);
                    if (check.negativeStock()) {
                        row.lblMeta.setText("⚠ Negative Stock: " + MoneyUtils.scaleDisplay(check.projectedQty()) + " " + item.unitSymbol());
                        row.lblMeta.getStyleClass().remove("balance-hint-label");
                        if (!row.lblMeta.getStyleClass().contains("negative-text")) row.lblMeta.getStyleClass().add("negative-text");
                    } else {
                        row.lblMeta.setText("Avail: " + MoneyUtils.scaleDisplay(check.baseAvailableQty()) + " " + item.unitSymbol());
                        row.lblMeta.getStyleClass().remove("negative-text");
                        if (!row.lblMeta.getStyleClass().contains("balance-hint-label")) row.lblMeta.getStyleClass().add("balance-hint-label");
                    }
                } else {
                    row.lblMeta.setText("Current Stock: " + MoneyUtils.scaleDisplay(baseAvail) + " " + item.unitSymbol());
                }
            }
        }
    }

    private VoucherInventoryEntry buildMovement(StockRowSlot row, MovementType type, int lineNo, boolean lenient) {
        StockItem item = row.cmbItem.getValue();
        BigDecimal qty = parseDecimal(row.txtQty.getText());
        BigDecimal rate = parseDecimal(row.txtRate.getText());
        if (item == null) {
            if (!lenient && MoneyUtils.isPositive(qty)) {
                throw new AccountingValidationException("Select a valid Stock Item.");
            }
            return null;
        }
        if (!MoneyUtils.isPositive(qty)) {
            if (!lenient) {
                throw new AccountingValidationException("Quantity must be greater than zero for '" + item.name() + "'.");
            }
            return null;
        }
        BigDecimal amt = MoneyUtils.multiply(qty, rate);
        Godown g = row.cmbGodown.isVisible() ? row.cmbGodown.getValue() : null;
        return new VoucherInventoryEntry(
                0L, lineNo, item.id(), item.name(),
                g != null ? g.id() : null, type,
                qty, rate, MoneyUtils.ZERO, amt,
                item.hsnSacCode(), MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO, MoneyUtils.ZERO
        );
    }

    private BigDecimal sumSlotAmounts(List<StockRowSlot> slots) {
        BigDecimal sum = MoneyUtils.ZERO;
        for (StockRowSlot row : slots) {
            if (row.cmbItem.getValue() != null) {
                sum = MoneyUtils.add(sum, MoneyUtils.multiply(parseDecimal(row.txtQty.getText()), parseDecimal(row.txtRate.getText())));
            }
        }
        return sum;
    }

    private BigDecimal sumSlotQty(List<StockRowSlot> slots) {
        BigDecimal sum = MoneyUtils.ZERO;
        for (StockRowSlot row : slots) {
            if (row.cmbItem.getValue() != null) {
                sum = MoneyUtils.add(sum, parseDecimal(row.txtQty.getText()));
            }
        }
        return sum;
    }

    private static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) return MoneyUtils.ZERO;
        try {
            return MoneyUtils.scaleInternal(MoneyUtils.of(raw.trim()));
        } catch (Exception ignored) {
            return MoneyUtils.ZERO;
        }
    }

    private static boolean isOwnedBy(Node focusOwner, Node control) {
        Node cur = focusOwner;
        while (cur != null) {
            if (cur == control) return true;
            cur = cur.getParent();
        }
        return false;
    }
}

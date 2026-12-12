package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.application.CostCentreService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.CostCentre;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.CostCentreAllocation;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Keyboard-driven Cost Centre Allocation modal enforcing 100% BigDecimal split
 * of a ledger line amount across one or more Cost Centres.
 */
public final class CostCentreAllocationModal {

    private CostCentreAllocationModal() {
    }

    private static final class RowSlot {
        final ComboBox<CostCentre> cmbCostCentre = new ComboBox<>();
        final TextField txtAmount = new TextField();
        final Button btnRemove = new Button("×");
        final HBox box = new HBox(8);
    }

    public static Optional<List<CostCentreAllocation>> showAndWait(
            ApplicationContext context,
            Window owner,
            long ledgerId,
            String ledgerName,
            DrCr entryType,
            BigDecimal targetAmount,
            List<CostCentreAllocation> existing
    ) {
        List<CostCentre> costCentres = context.createCostCentreService()
                .map(CostCentreService::listActiveCostCentres)
                .orElse(List.of());
        if (costCentres.isEmpty()) {
            return Optional.empty();
        }

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Cost Centre Allocation — " + ledgerName);
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        Label lblTarget = new Label("Allocate " + IndianCurrencyFormatter.format(targetAmount) + " (" + entryType.getLabel() + ")");
        lblTarget.setStyle("-fx-font-weight: bold; -fx-font-size: 13px;");
        Label lblRemaining = new Label();
        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        VBox rowsBox = new VBox(6);
        List<RowSlot> slots = new ArrayList<>();

        Runnable updateRemaining = () -> {
            BigDecimal sum = BigDecimal.ZERO;
            for (RowSlot s : slots) {
                try {
                    if (!s.txtAmount.getText().isBlank()) {
                        sum = sum.add(MoneyUtils.scaleInternal(new BigDecimal(s.txtAmount.getText().trim())));
                    }
                } catch (NumberFormatException ignored) {
                    // Ignore partial input
                }
            }
            BigDecimal rem = MoneyUtils.subtract(targetAmount, sum);
            lblRemaining.setText("Remaining: " + IndianCurrencyFormatter.format(rem));
        };

        java.util.function.BiConsumer<CostCentre, BigDecimal> addRow = (cc, amt) -> {
            RowSlot slot = new RowSlot();
            slot.cmbCostCentre.setItems(FXCollections.observableArrayList(costCentres));
            slot.cmbCostCentre.setConverter(new StringConverter<>() {
                @Override public String toString(CostCentre c) { return c == null ? "" : c.name(); }
                @Override public CostCentre fromString(String s) { return null; }
            });
            slot.cmbCostCentre.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(slot.cmbCostCentre, Priority.ALWAYS);
            slot.cmbCostCentre.setValue(cc != null ? cc : costCentres.getFirst());

            slot.txtAmount.setPrefWidth(130);
            slot.txtAmount.setAlignment(Pos.CENTER_RIGHT);
            slot.txtAmount.setText(amt != null ? MoneyUtils.scaleDisplay(amt).toPlainString() : "0.00");
            slot.txtAmount.textProperty().addListener((obs, o, n) -> updateRemaining.run());

            slot.btnRemove.getStyleClass().add("top-icon-btn");
            slot.btnRemove.setOnAction(e -> {
                if (slots.size() > 1) {
                    slots.remove(slot);
                    rowsBox.getChildren().remove(slot.box);
                    updateRemaining.run();
                }
            });

            slot.box.setAlignment(Pos.CENTER_LEFT);
            slot.box.getChildren().addAll(slot.cmbCostCentre, slot.txtAmount, slot.btnRemove);
            slots.add(slot);
            rowsBox.getChildren().add(slot.box);
            updateRemaining.run();
        };

        if (existing != null && !existing.isEmpty()) {
            for (CostCentreAllocation a : existing) {
                CostCentre match = costCentres.stream()
                        .filter(c -> c.id() == a.costCentreId()).findFirst().orElse(costCentres.getFirst());
                addRow.accept(match, a.amount());
            }
        } else {
            addRow.accept(costCentres.getFirst(), targetAmount);
        }

        Button btnAdd = new Button("+ Add Cost Centre");
        btnAdd.getStyleClass().add("top-icon-btn");
        btnAdd.setOnAction(e -> addRow.accept(costCentres.getFirst(), BigDecimal.ZERO));

        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");
        Button btnSave = new Button("Accept (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");

        List<CostCentreAllocation>[] resultHolder = new List[1];

        Runnable acceptAction = () -> {
            try {
                List<CostCentreAllocation> out = new ArrayList<>();
                for (RowSlot s : slots) {
                    CostCentre cc = s.cmbCostCentre.getValue();
                    if (cc == null) continue;
                    BigDecimal amt = new BigDecimal(s.txtAmount.getText().trim());
                    out.add(new CostCentreAllocation(0L, 0L, null, ledgerId, cc.id(), cc.name(), entryType, amt));
                }
                CostCentreService.validateAllocations(targetAmount, out);
                resultHolder[0] = out;
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };

        btnSave.setOnAction(e -> acceptAction.run());
        btnCancel.setOnAction(e -> dialog.close());

        ScrollPane scroll = new ScrollPane(rowsBox);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefHeight(210);
        scroll.getStyleClass().add("coa-scroll-clean");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        VBox root = new VBox(10, lblTarget, scroll,
                new HBox(10, btnAdd, spacer, lblRemaining),
                lblError,
                new HBox(8, btnCancel, btnSave));
        root.setPadding(new Insets(14));

        Scene scene = new Scene(root, 480, 340);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                acceptAction.run();
                event.consume();
            }
        });

        dialog.setScene(scene);
        dialog.showAndWait();
        return Optional.ofNullable(resultHolder[0]);
    }
}

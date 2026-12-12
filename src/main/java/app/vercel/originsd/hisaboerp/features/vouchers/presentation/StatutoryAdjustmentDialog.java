package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Alt+J Statutory Adjustment selector for Journal Vouchers (F7) supporting GST & TDS adjustment reasons.
 */
public final class StatutoryAdjustmentDialog {

    private static final List<String> STANDARD_REASONS = List.of(
            "None (Regular Journal)",
            "GST: Increase of Tax Liability",
            "GST: Reversal of Input Tax Credit (Rule 42/43)",
            "GST: Ineligible Input Tax Credit (Sec 17(5))",
            "GST: Import / Reverse Charge Liability",
            "GST: Input Tax Credit Adjustment",
            "TDS: Tax Deduction at Source",
            "TDS: Interest / Late Fee Adjustment"
    );

    private StatutoryAdjustmentDialog() {
    }

    public static Optional<String> showAndWait(
            ApplicationContext context,
            Window owner,
            Node returnFocusTarget,
            String currentReason
    ) {
        if (returnFocusTarget != null) {
            context.getFocusStack().push(returnFocusTarget);
        }

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Statutory Adjustment (Alt+J)");
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        ComboBox<String> cmbReason = new ComboBox<>(FXCollections.observableArrayList(STANDARD_REASONS));
        cmbReason.setPrefWidth(360);
        if (currentReason != null && !currentReason.isBlank() && STANDARD_REASONS.contains(currentReason)) {
            cmbReason.setValue(currentReason);
        } else {
            cmbReason.setValue(STANDARD_REASONS.getFirst());
        }

        TextField txtCustomNotes = new TextField(
                (currentReason != null && !STANDARD_REASONS.contains(currentReason)) ? currentReason : ""
        );
        txtCustomNotes.setPromptText("Optional custom statutory remark / section...");

        Button btnApply = new Button("Apply (Enter)");
        btnApply.getStyleClass().add("brand-primary-btn");
        Button btnClear = new Button("Clear");
        btnClear.getStyleClass().add("top-icon-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        AtomicReference<String> resultRef = new AtomicReference<>();
        Runnable apply = () -> {
            String custom = txtCustomNotes.getText() == null ? "" : txtCustomNotes.getText().trim();
            String selected = cmbReason.getValue();
            if (!custom.isEmpty()) {
                resultRef.set(custom);
            } else if (selected == null || selected.startsWith("None")) {
                resultRef.set("");
            } else {
                resultRef.set(selected);
            }
            dialog.close();
        };

        btnApply.setOnAction(e -> apply.run());
        btnClear.setOnAction(e -> {
            resultRef.set("");
            dialog.close();
        });
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10,
                new Label("Select GST / TDS Statutory Adjustment Reason:"),
                cmbReason,
                new Label("Custom Statutory Remark (Optional):"),
                txtCustomNotes,
                new HBox(8, btnClear, btnCancel, btnApply)
        );
        root.setPadding(new Insets(14));

        Scene scene = new Scene(root);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.getCode() == KeyCode.ENTER || (event.isControlDown() && event.getCode() == KeyCode.A)) {
                apply.run();
                event.consume();
            }
        });

        dialog.setScene(scene);
        dialog.sizeToScene();
        dialog.setResizable(false);
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
        return Optional.ofNullable(resultRef.get());
    }
}

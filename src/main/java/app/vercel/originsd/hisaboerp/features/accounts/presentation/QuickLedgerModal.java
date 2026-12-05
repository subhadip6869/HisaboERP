package app.vercel.originsd.hisaboerp.features.accounts.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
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
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Alt+C Secondary Master Creation modal.
 * Pushes the active focus target onto FocusStack, creates a new Ledger inline,
 * and restores focus to the exact originating input control.
 */
public final class QuickLedgerModal {

    private QuickLedgerModal() {
    }

    public static Optional<Ledger> showAndWait(ApplicationContext context, Window owner, Node returnFocusTarget) {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            return Optional.empty();
        }
        AccountMasterService service = serviceOpt.get();
        context.getFocusStack().push(returnFocusTarget);

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Quick Ledger Creation (Alt+C)");
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        TextField txtName = new TextField();
        txtName.setPromptText("Ledger Name");
        ComboBox<AccountGroup> cmbGroup = new ComboBox<>(FXCollections.observableArrayList(service.listAllGroups()));
        SearchableComboBoxSupport.install(cmbGroup, g -> g.name() + " [" + g.nature().getDisplayName() + "]");
        if (!cmbGroup.getItems().isEmpty()) {
            cmbGroup.getSelectionModel().selectFirst();
        }
        TextField txtOpening = new TextField("0.00");
        ComboBox<DrCr> cmbDrCr = new ComboBox<>(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.getSelectionModel().select(DrCr.DR);
        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(8);
        grid.addRow(0, new Label("Name *"), txtName);
        grid.addRow(1, new Label("Under Group *"), cmbGroup);
        grid.addRow(2, new Label("Opening Balance"), txtOpening);
        grid.addRow(3, new Label("Dr / Cr"), cmbDrCr);

        AtomicReference<Ledger> resultRef = new AtomicReference<>();
        Button btnSave = new Button("Create (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        Runnable saveAction = () -> {
            try {
                Optional<AccountGroup> groupOpt = SearchableComboBoxSupport.requireValidSelection(cmbGroup);
                if (groupOpt.isEmpty()) {
                    lblError.setText("Select a valid Account Group from the list.");
                    cmbGroup.requestFocus();
                    return;
                }
                if (cmbDrCr.getValue() == null) {
                    lblError.setText("Select Dr or Cr.");
                    cmbDrCr.requestFocus();
                    return;
                }
                AccountGroup g = groupOpt.get();
                Ledger created = service.createLedger(
                        txtName.getText(),
                        g.id(),
                        MoneyUtils.of(txtOpening.getText()),
                        cmbDrCr.getValue(),
                        null,
                        null
                );
                resultRef.set(created);
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };

        btnSave.setOnAction(e -> saveAction.run());
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10, grid, lblError, new HBox(8, btnCancel, btnSave));
        root.setPadding(new Insets(14));

        Scene scene = new Scene(root, 420, 240);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                saveAction.run();
                event.consume();
            }
        });

        dialog.setScene(scene);
        dialog.showAndWait();
        context.getFocusStack().popAndRestore();
        return Optional.ofNullable(resultRef.get());
    }
}

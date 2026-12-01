package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Optional;

/**
 * F11 Company Features dialog for toggling Inventory, GST, TDS, and Cost Centres.
 */
public final class CompanyFeaturesModal {

    private CompanyFeaturesModal() {
    }

    public static void showAndWait(ApplicationContext context, Window owner) {
        Optional<ActiveCompanySession> sessionOpt = context.getActiveSession();
        if (sessionOpt.isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION, "Open or create a company first (F1).");
            alert.setTitle("Company Features (F11)");
            alert.setHeaderText(null);
            alert.showAndWait();
            return;
        }

        CompanyProfile profile = sessionOpt.get().getProfile();
        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Company Features (F11) - " + profile.name());
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        CheckBox chkInventory = new CheckBox("Enable Inventory & Stock Management");
        chkInventory.setSelected(profile.enableInventory());

        CheckBox chkGst = new CheckBox("Enable GST (CGST / SGST / IGST & GSTR-1/3B)");
        chkGst.setSelected(profile.enableGst());

        CheckBox chkTds = new CheckBox("Enable TDS (Tax Deducted at Source)");
        chkTds.setSelected(profile.enableTds());

        CheckBox chkCostCentres = new CheckBox("Enable Cost Centres");
        chkCostCentres.setSelected(profile.enableCostCentres());

        Label lblError = new Label();
        lblError.getStyleClass().add("negative-text");

        Button btnSave = new Button("Save Features (Ctrl+A)");
        btnSave.getStyleClass().add("brand-primary-btn");
        Button btnCancel = new Button("Cancel (Esc)");
        btnCancel.getStyleClass().add("top-icon-btn");

        Runnable saveAction = () -> {
            try {
                context.getCompanyService().updateCompanyFeatures(
                        chkInventory.isSelected(),
                        chkGst.isSelected(),
                        chkTds.isSelected(),
                        chkCostCentres.isSelected()
                );
                dialog.close();
            } catch (Exception ex) {
                lblError.setText(ex.getMessage());
            }
        };

        btnSave.setOnAction(e -> saveAction.run());
        btnCancel.setOnAction(e -> dialog.close());

        VBox root = new VBox(10,
                new Label("Configure active features for " + profile.name() + ":"),
                chkInventory, chkGst, chkTds, chkCostCentres,
                lblError,
                new HBox(8, btnCancel, btnSave)
        );
        root.setPadding(new Insets(16));

        Scene scene = new Scene(root, 430, 250);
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
    }
}

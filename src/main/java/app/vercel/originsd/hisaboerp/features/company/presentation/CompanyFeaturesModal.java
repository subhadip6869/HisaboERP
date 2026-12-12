package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Optional;

/**
 * F11 Company Features dialog launcher loading {@code CompanyFeaturesDialog.fxml}.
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

        try {
            FXMLLoader loader = new FXMLLoader(CompanyFeaturesModal.class.getResource(
                    "/app/vercel/originsd/hisaboerp/features/company/CompanyFeaturesDialog.fxml"));
            Parent root = loader.load();
            CompanyFeaturesController controller = loader.getController();
            controller.initializeContext(context, dialog, profile);

            Scene scene = new Scene(root, 900, 520);
            context.getThemeManager().applyThemeToScene(scene);
            scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                if (event.getCode() == KeyCode.ESCAPE) {
                    dialog.close();
                    event.consume();
                } else if (event.isControlDown() && event.getCode() == KeyCode.A) {
                    controller.onSave();
                    event.consume();
                }
            });

            dialog.setScene(scene);
            dialog.showAndWait();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to open Company Features dialog", ex);
        }
    }
}

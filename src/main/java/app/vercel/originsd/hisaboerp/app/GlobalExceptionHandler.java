package app.vercel.originsd.hisaboerp.app;

import javafx.application.Platform;
import javafx.scene.control.Alert;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Global uncaught exception handler that logs failures and notifies the user safely on the FX thread.
 */
public final class GlobalExceptionHandler implements Thread.UncaughtExceptionHandler {

    private static final Logger LOGGER = Logger.getLogger(GlobalExceptionHandler.class.getName());

    @Override
    public void uncaughtException(Thread thread, Throwable throwable) {
        LOGGER.log(Level.SEVERE, "Uncaught exception in thread " + thread.getName(), throwable);
        if (Platform.isFxApplicationThread()) {
            showErrorDialog(throwable);
        } else {
            try {
                Platform.runLater(() -> showErrorDialog(throwable));
            } catch (IllegalStateException ignored) {
                // JavaFX toolkit not initialized (e.g. headless unit tests)
            }
        }
    }

    private void showErrorDialog(Throwable throwable) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("HisaboERP - Unexpected Error");
        alert.setHeaderText("An unexpected error occurred");
        String message = throwable.getMessage() != null ? throwable.getMessage() : throwable.getClass().getSimpleName();
        alert.setContentText(message);
        alert.showAndWait();
    }
}

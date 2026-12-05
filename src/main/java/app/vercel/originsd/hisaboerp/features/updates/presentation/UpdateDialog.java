package app.vercel.originsd.hisaboerp.features.updates.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo;
import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo.ReleaseAsset;
import app.vercel.originsd.hisaboerp.features.updates.UpdateService;
import app.vercel.originsd.hisaboerp.features.updates.UpdateService.Status;
import app.vercel.originsd.hisaboerp.features.updates.UpdateService.UpdateCheckResult;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-app GitHub Releases update checker, downloader, and installer launcher dialog.
 */
public final class UpdateDialog {

    private UpdateDialog() {
    }

    public static void showAndWait(ApplicationContext context, Window owner) {
        UpdateService updateService = new UpdateService();
        String currentVersion = HisaboApplication.getAppVersion();

        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Check for Updates - " + HisaboApplication.APP_NAME);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        if (owner != null && owner.getScene() != null) {
            dialog.getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        } else if (context != null && context.getThemeManager() != null) {
            dialog.getDialogPane().getStylesheets().add(
                    UpdateDialog.class.getResource(context.getThemeManager().getCurrentTheme().getStylesheetResource()).toExternalForm()
            );
        }

        Label lblHeader = new Label("Software Update");
        lblHeader.setStyle("-fx-font-weight: bold; -fx-font-size: 15px;");

        Label lblCurrent = new Label("Installed Version: v" + currentVersion);
        lblCurrent.getStyleClass().add("secondary-text");

        Label lblStatus = new Label("Checking GitHub Releases for updates...");
        lblStatus.setWrapText(true);

        ProgressBar progressBar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
        progressBar.setMaxWidth(Double.MAX_VALUE);

        Label lblProgressDetail = new Label("");
        lblProgressDetail.getStyleClass().add("secondary-text");

        TextArea txtReleaseNotes = new TextArea();
        txtReleaseNotes.setEditable(false);
        txtReleaseNotes.setWrapText(true);
        txtReleaseNotes.setPrefRowCount(8);
        txtReleaseNotes.setVisible(false);
        txtReleaseNotes.setManaged(false);

        Button btnAction = new Button("Download & Install");
        btnAction.getStyleClass().add("brand-primary-btn");
        btnAction.setDisable(true);
        btnAction.setVisible(false);
        btnAction.setManaged(false);

        Button btnRetry = new Button("Check Again");
        btnRetry.getStyleClass().add("top-icon-btn");
        btnRetry.setVisible(false);
        btnRetry.setManaged(false);

        Button btnCancelDownload = new Button("Cancel Download");
        btnCancelDownload.getStyleClass().add("top-icon-btn");
        btnCancelDownload.setVisible(false);
        btnCancelDownload.setManaged(false);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actionRow = new HBox(8, spacer, btnRetry, btnCancelDownload, btnAction);

        VBox content = new VBox(10,
                lblHeader,
                lblCurrent,
                lblStatus,
                progressBar,
                lblProgressDetail,
                txtReleaseNotes,
                actionRow
        );
        content.setPadding(new Insets(12));
        content.setPrefWidth(520);

        dialog.getDialogPane().setContent(content);
        ButtonType closeButtonType = new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().add(closeButtonType);

        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean downloading = new AtomicBoolean(false);

        Runnable runCheck = () -> {
            cancelled.set(false);
            lblStatus.setText("Checking GitHub Releases for updates...");
            lblProgressDetail.setText("Repository: " + HisaboApplication.GITHUB_REPO);
            progressBar.setVisible(true);
            progressBar.setManaged(true);
            progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
            txtReleaseNotes.setVisible(false);
            txtReleaseNotes.setManaged(false);
            btnAction.setVisible(false);
            btnAction.setManaged(false);
            btnRetry.setVisible(false);
            btnRetry.setManaged(false);

            updateService.checkForUpdates(currentVersion).thenAccept(result -> Platform.runLater(() ->
                    applyCheckResult(
                            result,
                            updateService,
                            lblStatus,
                            lblProgressDetail,
                            progressBar,
                            txtReleaseNotes,
                            btnAction,
                            btnRetry,
                            btnCancelDownload,
                            cancelled,
                            downloading,
                            dialog
                    )
            ));
        };

        btnRetry.setOnAction(e -> runCheck.run());
        dialog.setOnCloseRequest(e -> {
            if (downloading.get()) {
                cancelled.set(true);
            }
        });

        runCheck.run();
        dialog.showAndWait();
    }

    private static void applyCheckResult(
            UpdateCheckResult result,
            UpdateService updateService,
            Label lblStatus,
            Label lblProgressDetail,
            ProgressBar progressBar,
            TextArea txtReleaseNotes,
            Button btnAction,
            Button btnRetry,
            Button btnCancelDownload,
            AtomicBoolean cancelled,
            AtomicBoolean downloading,
            Dialog<Void> dialog
    ) {
        progressBar.setVisible(false);
        progressBar.setManaged(false);
        lblStatus.setText(result.message());

        if (result.status() == Status.ERROR || result.status() == Status.NO_RELEASE_FOUND || result.status() == Status.UP_TO_DATE) {
            lblProgressDetail.setText("");
            btnRetry.setVisible(true);
            btnRetry.setManaged(true);
            return;
        }

        ReleaseInfo release = result.release();
        ReleaseAsset asset = result.matchedAsset();

        String notes = release.releaseNotes() == null || release.releaseNotes().isBlank()
                ? "Release " + release.tagName() + " is available on GitHub."
                : release.releaseNotes();
        txtReleaseNotes.setText(notes);
        txtReleaseNotes.setVisible(true);
        txtReleaseNotes.setManaged(true);

        if (asset == null) {
            lblProgressDetail.setText("Visit GitHub Releases to download manually: " + release.htmlUrl());
            btnRetry.setVisible(true);
            btnRetry.setManaged(true);
            return;
        }

        String sizeText = asset.sizeBytes() > 0 ? " (" + formatBytes(asset.sizeBytes()) + ")" : "";
        lblProgressDetail.setText("Installer: " + asset.name() + sizeText
                + "  •  Temp folder: " + UpdateService.resolveTempUpdateDirectory());

        btnAction.setText("Download & Install v" + release.version());
        btnAction.setDisable(false);
        btnAction.setVisible(true);
        btnAction.setManaged(true);

        btnAction.setOnAction(e -> startDownloadAndInstall(
                updateService,
                asset,
                lblStatus,
                lblProgressDetail,
                progressBar,
                btnAction,
                btnRetry,
                btnCancelDownload,
                cancelled,
                downloading,
                dialog
        ));
    }

    private static void startDownloadAndInstall(
            UpdateService updateService,
            ReleaseAsset asset,
            Label lblStatus,
            Label lblProgressDetail,
            ProgressBar progressBar,
            Button btnAction,
            Button btnRetry,
            Button btnCancelDownload,
            AtomicBoolean cancelled,
            AtomicBoolean downloading,
            Dialog<Void> dialog
    ) {
        cancelled.set(false);
        downloading.set(true);
        btnAction.setDisable(true);
        btnRetry.setVisible(false);
        btnRetry.setManaged(false);
        btnCancelDownload.setVisible(true);
        btnCancelDownload.setManaged(true);

        progressBar.setVisible(true);
        progressBar.setManaged(true);
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        lblStatus.setText("Downloading " + asset.name() + " to temporary folder...");

        btnCancelDownload.setOnAction(ev -> {
            cancelled.set(true);
            btnCancelDownload.setDisable(true);
            lblStatus.setText("Cancelling download...");
        });

        updateService.downloadAsset(
                asset,
                (downloaded, total) -> Platform.runLater(() -> {
                    if (total > 0) {
                        double pct = Math.min(1.0, (double) downloaded / (double) total);
                        progressBar.setProgress(pct);
                        lblProgressDetail.setText(String.format(
                                Locale.ROOT,
                                "%s / %s (%.0f%%)",
                                formatBytes(downloaded),
                                formatBytes(total),
                                pct * 100.0
                        ));
                    } else {
                        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
                        lblProgressDetail.setText("Downloaded " + formatBytes(downloaded));
                    }
                }),
                cancelled::get
        ).whenComplete((downloadedPath, error) -> Platform.runLater(() -> {
            downloading.set(false);
            btnCancelDownload.setVisible(false);
            btnCancelDownload.setManaged(false);
            btnCancelDownload.setDisable(false);

            if (error != null) {
                progressBar.setVisible(false);
                progressBar.setManaged(false);
                String msg = error.getCause() != null ? error.getCause().getMessage() : error.getMessage();
                lblStatus.setText(cancelled.get() ? "Download cancelled." : "Download failed: " + msg);
                btnAction.setDisable(false);
                btnRetry.setVisible(true);
                btnRetry.setManaged(true);
                return;
            }

            launchInstaller(downloadedPath, updateService, lblStatus, lblProgressDetail, btnAction, dialog);
        }));
    }

    private static void launchInstaller(
            Path downloadedPath,
            UpdateService updateService,
            Label lblStatus,
            Label lblProgressDetail,
            Button btnAction,
            Dialog<Void> dialog
    ) {
        try {
            lblStatus.setText("Download complete. Launching installer and closing HisaboERP...");
            lblProgressDetail.setText("Temporary installer will be deleted automatically after installation: " + downloadedPath);
            updateService.launchInstallerAndCleanup(downloadedPath);
            dialog.close();
            Platform.exit();
        } catch (Exception ex) {
            lblStatus.setText("Failed to launch installer: " + ex.getMessage());
            btnAction.setDisable(false);
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.ROOT, "%.2f MB", mb);
    }
}

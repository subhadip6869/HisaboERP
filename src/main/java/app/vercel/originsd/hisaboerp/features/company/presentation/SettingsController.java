package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.core.theme.Theme;
import app.vercel.originsd.hisaboerp.features.updates.presentation.UpdateDialog;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.DirectoryChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Controller for F12 Application Settings (Data Directory & Theme configuration).
 */
public class SettingsController implements ViewLifecycle {

    @FXML private TextField txtDataDir;
    @FXML private ComboBox<Theme> cmbTheme;
    @FXML private ComboBox<SideLabelStyle> cmbSideLabelStyle;
    @FXML private Label lblConfigPath;
    @FXML private Label lblLogsPath;
    @FXML private Label lblStatus;
    @FXML private Label lblAppVersion;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        TooltipHelper.installOnTextField(txtDataDir, "Directory where company SQLite databases and backups are stored");
        TooltipHelper.bindDynamicText(lblConfigPath);
        TooltipHelper.bindDynamicText(lblLogsPath);
        TooltipHelper.bindDynamicValue(cmbTheme, "Select application color theme");
        txtDataDir.setText(context.getDefaultDataDirectory().toString());
        lblConfigPath.setText(context.getAppPaths().getConfigFile().toString());
        lblLogsPath.setText(context.getAppPaths().getLogsDirectory().toString());
        if (lblAppVersion != null) {
            lblAppVersion.setText("Installed Version: v" + HisaboApplication.getAppVersion());
        }

        cmbTheme.setItems(FXCollections.observableArrayList(Theme.values()));
        cmbTheme.setConverter(new StringConverter<>() {
            @Override public String toString(Theme t) { return t == null ? "" : t.getDisplayName(); }
            @Override public Theme fromString(String s) { return null; }
        });
        cmbTheme.setValue(context.getThemeManager().getCurrentTheme());

        if (cmbSideLabelStyle != null) {
            cmbSideLabelStyle.setItems(FXCollections.observableArrayList(SideLabelStyle.values()));
            cmbSideLabelStyle.setConverter(new StringConverter<>() {
                @Override public String toString(SideLabelStyle s) { return s == null ? "" : s.getDisplayName(); }
                @Override public SideLabelStyle fromString(String str) { return null; }
            });
            cmbSideLabelStyle.setValue(context.getConfigService().getVoucherSideLabelStyle());
        }
    }

    @Override
    public void onShow() {
        txtDataDir.setText(context.getDefaultDataDirectory().toString());
        cmbTheme.setValue(context.getThemeManager().getCurrentTheme());
        if (cmbSideLabelStyle != null) {
            cmbSideLabelStyle.setValue(context.getConfigService().getVoucherSideLabelStyle());
        }
    }

    @Override
    public boolean hasUnsavedChanges() {
        String currentDir = txtDataDir.getText() == null ? "" : txtDataDir.getText().trim();
        boolean dirChanged = !currentDir.equals(context.getDefaultDataDirectory().toString());
        boolean themeChanged = cmbTheme.getValue() != null && cmbTheme.getValue() != context.getThemeManager().getCurrentTheme();
        boolean sideChanged = cmbSideLabelStyle != null && cmbSideLabelStyle.getValue() != null
                && cmbSideLabelStyle.getValue() != context.getConfigService().getVoucherSideLabelStyle();
        return dirChanged || themeChanged || sideChanged;
    }

    @FXML
    private void onBrowseDataDir() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Company Data Directory");
        Path current = Path.of(txtDataDir.getText().trim());
        if (Files.isDirectory(current)) {
            chooser.setInitialDirectory(current.toFile());
        }
        File selected = chooser.showDialog(txtDataDir.getScene().getWindow());
        if (selected != null) {
            txtDataDir.setText(selected.getAbsolutePath());
        }
    }

    @FXML
    private void onResetDefaultPath() {
        txtDataDir.setText(context.getAppPaths().getDefaultCompanyDataDirectory().toString());
    }

    @FXML
    private void onSaveSettings() {
        try {
            Path newDir = Path.of(txtDataDir.getText().trim()).toAbsolutePath().normalize();
            Files.createDirectories(newDir);
            context.getConfigService().setCompanyDataDirectory(newDir);

            Theme selectedTheme = cmbTheme.getValue();
            if (selectedTheme != null) {
                context.getThemeManager().applyTheme(selectedTheme);
            }
            if (cmbSideLabelStyle != null && cmbSideLabelStyle.getValue() != null) {
                context.getConfigService().setVoucherSideLabelStyle(cmbSideLabelStyle.getValue());
            }
            lblStatus.setText("Settings saved. Data directory: " + newDir);
        } catch (Exception ex) {
            lblStatus.setText("Error saving settings: " + ex.getMessage());
        }
    }

    @FXML
    private void onCheckForUpdates() {
        UpdateDialog.showAndWait(
                context,
                txtDataDir.getScene() != null ? txtDataDir.getScene().getWindow() : null
        );
    }
}

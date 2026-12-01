package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.domain.BackupManifest;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanySummary;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * Controller for local company creation, selection (F1), shutting (Alt+F1), and .hbk backup/restore (Alt+F3).
 */
public class CompanyManagementController {

    @FXML private TableView<CompanySummary> tblCompanies;
    @FXML private TableColumn<CompanySummary, String> colCode;
    @FXML private TableColumn<CompanySummary, String> colName;
    @FXML private TableColumn<CompanySummary, String> colState;
    @FXML private TableColumn<CompanySummary, String> colGstin;

    @FXML private TextField txtCompanyName;
    @FXML private TextField txtStateName;
    @FXML private TextField txtStateCode;
    @FXML private TextField txtGstin;
    @FXML private DatePicker dpFyStart;
    @FXML private Label lblCompanyStatus;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        colCode.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().companyCode()));
        colName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colState.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().stateName()));
        colGstin.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().gstin() == null ? "-" : c.getValue().gstin()));

        dpFyStart.setValue(FinancialYear.current().getStartDate());
        onRefreshCompanies();
    }

    @FXML
    private void onRefreshCompanies() {
        List<CompanySummary> companies = context.getCompanyService().discoverCompanies();
        tblCompanies.setItems(FXCollections.observableArrayList(companies));
        if (!companies.isEmpty()) {
            tblCompanies.getSelectionModel().selectFirst();
        }
    }

    @FXML
    private void onOpenSelectedCompany() {
        CompanySummary selected = tblCompanies.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblCompanyStatus.setText("Select a company from the table first.");
            return;
        }
        ActiveCompanySession session = context.getCompanyService().openCompany(selected.companyDirectory());
        lblCompanyStatus.setText("Opened: " + session.getProfile().name() + " (" + session.getProfile().companyCode() + ")");
    }

    @FXML
    private void onShutActiveCompany() {
        context.getCompanyService().shutActiveCompany();
        lblCompanyStatus.setText("Active company closed.");
    }

    @FXML
    private void onCreateCompany() {
        try {
            LocalDate fyStart = dpFyStart.getValue() != null ? dpFyStart.getValue() : FinancialYear.current().getStartDate();
            ActiveCompanySession session = context.getCompanyService().createCompany(
                    txtCompanyName.getText(),
                    txtStateName.getText(),
                    txtStateCode.getText(),
                    txtGstin.getText(),
                    fyStart
            );
            txtCompanyName.clear();
            txtGstin.clear();
            onRefreshCompanies();
            lblCompanyStatus.setText("Created & opened: " + session.getProfile().name()
                    + " [" + session.getProfile().companyCode() + "]");
        } catch (Exception ex) {
            lblCompanyStatus.setText("Error: " + ex.getMessage());
        }
    }

    @FXML
    private void onBackupSelectedCompany() {
        CompanySummary selected = tblCompanies.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblCompanyStatus.setText("Select a company to back up.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save Portable HisaboERP Backup (.hbk)");
        chooser.setInitialFileName("Hisabo_" + selected.companyCode() + ".hbk");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("HisaboERP Backup (*.hbk)", "*.hbk"));
        File file = chooser.showSaveDialog(tblCompanies.getScene().getWindow());
        if (file == null) {
            return;
        }
        BackupManifest manifest = context.getCompanyBackupService().createBackup(selected.companyDirectory(), file.toPath());
        lblCompanyStatus.setText("Backup saved (" + file.getName() + "), SHA-256: " + manifest.sha256Checksum().substring(0, 12) + "...");
    }

    @FXML
    private void onRestoreFromHbk() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select HisaboERP Backup (.hbk)");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("HisaboERP Backup (*.hbk)", "*.hbk"));
        File file = chooser.showOpenDialog(tblCompanies.getScene().getWindow());
        if (file == null) {
            return;
        }
        Path dataRoot = context.getDefaultDataDirectory();
        String newCode = context.getCompanyService().allocateNextCompanyCode(dataRoot);
        Path targetDir = dataRoot.resolve(newCode);
        CompanyProfile restored = context.getCompanyBackupService().restoreBackup(file.toPath(), targetDir);
        onRefreshCompanies();
        lblCompanyStatus.setText("Restored '" + restored.name() + "' into folder " + newCode + " (SHA-256 verified).");
    }
}

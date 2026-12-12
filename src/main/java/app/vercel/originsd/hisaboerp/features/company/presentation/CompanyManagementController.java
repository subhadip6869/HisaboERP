package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.company.application.ActiveCompanySession;
import app.vercel.originsd.hisaboerp.features.company.domain.BackupManifest;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanySummary;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller for local company creation, selection (F1), shutting (Alt+F1), and .hbk backup/restore (Alt+F3).
 */
public class CompanyManagementController implements ViewLifecycle {

    private static final Logger LOGGER = Logger.getLogger(CompanyManagementController.class.getName());
    private static final DateTimeFormatter FY_FMT = DateTimeFormatter.ofPattern("d-MMM-yyyy");

    @FXML private TableView<CompanySummary> tblCompanies;
    @FXML private TableColumn<CompanySummary, String> colCode;
    @FXML private TableColumn<CompanySummary, String> colName;
    @FXML private TableColumn<CompanySummary, String> colFyFrom;
    @FXML private TableColumn<CompanySummary, String> colState;
    @FXML private TableColumn<CompanySummary, String> colGstin;

    @FXML private Label lblFormTitle;
    @FXML private Button btnSaveCompany;
    @FXML private Button btnCancelEdit;
    @FXML private TextField txtCompanyName;
    @FXML private TextField txtStateName;
    @FXML private TextField txtStateCode;
    @FXML private TextField txtGstin;
    @FXML private DatePicker dpFyStart;
    @FXML private Label lblCompanyStatus;

    private ApplicationContext context;
    private boolean editingActiveCompany = false;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        tblCompanies.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableTooltipSupport.enableCellTooltips(tblCompanies);
        TooltipHelper.installOnTextField(txtCompanyName, "Company legal / display name");
        TooltipHelper.installOnTextField(txtGstin, "15-character GSTIN (optional)");
        colCode.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().companyCode()));
        colName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colFyFrom.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().financialYearStart() == null ? "-" : c.getValue().financialYearStart().format(FY_FMT)));
        colState.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().stateName()));
        colGstin.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().gstin() == null ? "" : c.getValue().gstin().trim()));

        dpFyStart.setValue(FinancialYear.current().getStartDate());
        tblCompanies.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(CompanySummary item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().remove("active-company-row");
                if (!empty && item != null) {
                    String activeCode = context.getActiveSession()
                            .map(s -> s.getProfile().companyCode())
                            .orElse(null);
                    if (item.companyCode().equals(activeCode)) {
                        getStyleClass().add("active-company-row");
                    }
                }
            }
        });
        tblCompanies.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && tblCompanies.getSelectionModel().getSelectedItem() != null) {
                onOpenSelectedCompany();
            }
        });
        tblCompanies.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && tblCompanies.getSelectionModel().getSelectedItem() != null) {
                onOpenSelectedCompany();
                event.consume();
            }
        });
        onRefreshCompanies();
    }

    @Override
    public void onShow() {
        onRefreshCompanies();
    }

    @Override
    public boolean hasUnsavedChanges() {
        return editingActiveCompany
                || (txtCompanyName.getText() != null && !txtCompanyName.getText().isBlank())
                || (txtGstin.getText() != null && !txtGstin.getText().isBlank());
    }

    @FXML
    private void onRefreshCompanies() {
        List<CompanySummary> companies = context.getCompanyService().discoverCompanies();
        tblCompanies.setItems(FXCollections.observableArrayList(companies));
        String activeCode = context.getActiveSession()
                .map(s -> s.getProfile().companyCode())
                .orElse(null);
        if (activeCode != null) {
            companies.stream()
                    .filter(c -> c.companyCode().equals(activeCode))
                    .findFirst()
                    .ifPresent(c -> tblCompanies.getSelectionModel().select(c));
        } else if (!companies.isEmpty()) {
            tblCompanies.getSelectionModel().selectFirst();
        }
        tblCompanies.refresh();
        lblCompanyStatus.setText("Found " + companies.size() + " company(ies) in " + context.getDefaultDataDirectory());
    }

    @FXML
    private void onOpenSelectedCompany() {
        CompanySummary selected = tblCompanies.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblCompanyStatus.setText("Select a company from the table first.");
            return;
        }
        try {
            ActiveCompanySession session = context.getCompanyService().openCompany(selected.companyDirectory());
            tblCompanies.refresh();
            lblCompanyStatus.setText("Opened: " + session.getProfile().name()
                    + " (" + session.getProfile().companyCode() + ")");
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Failed to open company: " + selected.companyDirectory(), ex);
            lblCompanyStatus.setText("Error opening company: " + ex.getMessage());
        }
    }

    @FXML
    private void onShutActiveCompany() {
        context.getCompanyService().shutActiveCompany();
        tblCompanies.refresh();
        lblCompanyStatus.setText("Active company closed.");
    }

    @FXML
    private void onDeleteSelectedCompany() {
        CompanySummary selected = tblCompanies.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblCompanyStatus.setText("Select a company to delete.");
            return;
        }
        Alert confirm = new Alert(
                Alert.AlertType.CONFIRMATION,
                "Permanently delete company '" + selected.name() + "' (" + selected.companyCode() + ") and all its local data?",
                ButtonType.YES, ButtonType.NO
        );
        confirm.setTitle("Delete Company");
        confirm.setHeaderText(null);
        if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }
        try {
            context.getCompanyService().deleteCompany(selected.companyDirectory());
            onRefreshCompanies();
            lblCompanyStatus.setText("Deleted company: " + selected.name() + " (" + selected.companyCode() + ")");
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Failed to delete company: " + selected.companyDirectory(), ex);
            lblCompanyStatus.setText("Error deleting company: " + ex.getMessage());
        }
    }

    @FXML
    private void onEditActiveCompany() {
        var activeOpt = context.getActiveSession();
        if (activeOpt.isEmpty()) {
            lblCompanyStatus.setText("Open a company first to edit its details.");
            return;
        }
        CompanyProfile p = activeOpt.get().getProfile();
        editingActiveCompany = true;
        lblFormTitle.setText("Alter Company: " + p.name());
        btnSaveCompany.setText("Update Company");
        btnCancelEdit.setVisible(true);
        btnCancelEdit.setManaged(true);

        txtCompanyName.setText(p.name());
        txtStateName.setText(p.stateName());
        txtStateCode.setText(p.stateCode());
        txtGstin.setText(p.gstin() == null ? "" : p.gstin());
        dpFyStart.setValue(p.financialYearStart());
        dpFyStart.setDisable(true);
    }

    @FXML
    private void onCancelEdit() {
        editingActiveCompany = false;
        lblFormTitle.setText("Create New Company");
        btnSaveCompany.setText("Create & Seed Company (Ctrl+A)");
        btnCancelEdit.setVisible(false);
        btnCancelEdit.setManaged(false);
        txtCompanyName.clear();
        txtGstin.clear();
        dpFyStart.setDisable(false);
    }

    @FXML
    private void onSaveCompany() {
        try {
            if (editingActiveCompany) {
                CompanyProfile updated = context.getCompanyService().updateActiveCompany(
                        txtCompanyName.getText(),
                        txtStateName.getText(),
                        txtStateCode.getText(),
                        txtGstin.getText()
                );
                onCancelEdit();
                onRefreshCompanies();
                lblCompanyStatus.setText("Updated company: " + updated.name());
            } else {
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
            }
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Failed to save company", ex);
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

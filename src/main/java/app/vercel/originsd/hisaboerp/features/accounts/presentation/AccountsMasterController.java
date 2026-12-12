package app.vercel.originsd.hisaboerp.features.accounts.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Controller for viewing and creating Account Groups and Ledgers.
 */
public class AccountsMasterController implements ViewLifecycle {

    @FXML private TextField txtSearchLedger;
    @FXML private TableView<Ledger> tblLedgers;
    @FXML private TableColumn<Ledger, String> colLedgerName;
    @FXML private TableColumn<Ledger, String> colGroup;
    @FXML private TableColumn<Ledger, String> colBalance;
    @FXML private TableColumn<Ledger, String> colGstin;
    @FXML private Label lblStatus;
    @FXML private Label lblFormTitle;
    @FXML private Button btnSaveLedger;
    @FXML private Button btnCancelEdit;

    @FXML private TextField txtLedgerName;
    @FXML private ComboBox<AccountGroup> cmbGroup;
    @FXML private TextField txtOpeningBalance;
    @FXML private ComboBox<DrCr> cmbDrCr;
    @FXML private TextField txtGstin;
    @FXML private TextField txtStateCode;

    private ApplicationContext context;
    private Ledger editingLedger;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        colLedgerName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGroup.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));
        colBalance.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().currentBalance(), c.getValue().currentBalanceType())));
        colBalance.getStyleClass().add("money-cell");
        colGstin.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().gstin() == null ? "" : c.getValue().gstin().trim()));

        cmbDrCr.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.getSelectionModel().select(DrCr.DR);

        SearchableComboBoxSupport.install(cmbGroup, g -> g.name() + " [" + g.nature().getDisplayName() + "]");

        cmbGroup.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                cmbDrCr.getSelectionModel().select(newVal.nature().getNormalBalance());
            }
        });

        txtSearchLedger.textProperty().addListener((obs, oldVal, newVal) -> filterLedgers(newVal));
        onRefresh();
    }

    @Override
    public void onShow() {
        onRefresh();
    }

    @Override
    public boolean hasUnsavedChanges() {
        return editingLedger != null
                || (txtLedgerName.getText() != null && !txtLedgerName.getText().isBlank())
                || (txtGstin.getText() != null && !txtGstin.getText().isBlank());
    }

    @FXML
    private void onRefresh() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            tblLedgers.setItems(FXCollections.emptyObservableList());
            return;
        }
        AccountMasterService service = serviceOpt.get();
        List<AccountGroup> groups = service.listAllGroups();
        SearchableComboBoxSupport.setItems(cmbGroup, groups);
        if (!groups.isEmpty() && cmbGroup.getSelectionModel().isEmpty()) {
            cmbGroup.getSelectionModel().selectFirst();
        }
        tblLedgers.setItems(FXCollections.observableArrayList(service.listActiveLedgers()));
        lblStatus.setText("Loaded " + tblLedgers.getItems().size() + " active ledgers across " + groups.size() + " groups.");
    }

    private void filterLedgers(String query) {
        context.createAccountMasterService().ifPresent(service ->
                tblLedgers.setItems(FXCollections.observableArrayList(service.searchLedgers(query))));
    }

    @FXML
    private void onEditSelected() {
        Ledger selected = tblLedgers.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a ledger to edit.");
            return;
        }
        editingLedger = selected;
        lblFormTitle.setText("Alter Ledger: " + selected.name());
        btnSaveLedger.setText("Update Ledger");
        btnCancelEdit.setVisible(true);
        btnCancelEdit.setManaged(true);

        txtLedgerName.setText(selected.name());
        cmbGroup.getItems().stream()
                .filter(g -> g.id() == selected.groupId())
                .findFirst()
                .ifPresent(g -> cmbGroup.setValue(g));
        txtOpeningBalance.setText(MoneyUtils.scaleDisplay(selected.openingBalance()).toPlainString());
        txtOpeningBalance.setDisable(true);
        cmbDrCr.setValue(selected.openingBalanceType());
        cmbDrCr.setDisable(true);
        txtGstin.setText(selected.gstin() == null ? "" : selected.gstin());
        txtStateCode.setText(selected.stateCode() == null ? "19" : selected.stateCode());
    }

    @FXML
    private void onCancelEdit() {
        editingLedger = null;
        lblFormTitle.setText("Create Ledger (Alt+C)");
        btnSaveLedger.setText("Save Ledger (Ctrl+A)");
        btnCancelEdit.setVisible(false);
        btnCancelEdit.setManaged(false);
        txtLedgerName.clear();
        txtOpeningBalance.setText("0.00");
        txtOpeningBalance.setDisable(false);
        cmbDrCr.setDisable(false);
        txtGstin.clear();
    }

    @FXML
    private void onDeleteSelected() {
        Ledger selected = tblLedgers.getSelectionModel().getSelectedItem();
        if (selected == null) {
            lblStatus.setText("Select a ledger to delete.");
            return;
        }
        context.createAccountMasterService().ifPresent(service -> {
            try {
                service.deleteLedger(selected.id());
                onRefresh();
                lblStatus.setText("Deleted ledger: " + selected.name());
            } catch (Exception ex) {
                lblStatus.setText("Error: " + ex.getMessage());
            }
        });
    }

    @FXML
    private void onSaveLedger() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            return;
        }
        Optional<AccountGroup> groupOpt = SearchableComboBoxSupport.requireValidSelection(cmbGroup);
        if (groupOpt.isEmpty()) {
            lblStatus.setText("Select a valid Account Group from the list.");
            cmbGroup.requestFocus();
            return;
        }
        AccountGroup group = groupOpt.get();
        if (cmbDrCr.getValue() == null) {
            lblStatus.setText("Select Dr or Cr balance type.");
            cmbDrCr.requestFocus();
            return;
        }
        try {
            if (editingLedger != null) {
                Ledger updated = serviceOpt.get().updateLedger(
                        editingLedger.id(),
                        txtLedgerName.getText(),
                        group.id(),
                        txtGstin.getText(),
                        txtStateCode.getText()
                );
                onCancelEdit();
                onRefresh();
                lblStatus.setText("Updated ledger: " + updated.name());
            } else {
                BigDecimal opening = MoneyUtils.of(txtOpeningBalance.getText());
                Ledger created = serviceOpt.get().createLedger(
                        txtLedgerName.getText(),
                        group.id(),
                        opening,
                        cmbDrCr.getValue(),
                        txtGstin.getText(),
                        txtStateCode.getText()
                );
                txtLedgerName.clear();
                txtOpeningBalance.setText("0.00");
                txtGstin.clear();
                onRefresh();
                lblStatus.setText("Created ledger: " + created.name());
            }
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }
}

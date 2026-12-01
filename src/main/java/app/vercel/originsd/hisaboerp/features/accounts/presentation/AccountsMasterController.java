package app.vercel.originsd.hisaboerp.features.accounts.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.accounts.domain.AccountGroup;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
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
public class AccountsMasterController {

    @FXML private TextField txtSearchLedger;
    @FXML private TableView<Ledger> tblLedgers;
    @FXML private TableColumn<Ledger, String> colLedgerName;
    @FXML private TableColumn<Ledger, String> colGroup;
    @FXML private TableColumn<Ledger, String> colBalance;
    @FXML private TableColumn<Ledger, String> colGstin;
    @FXML private Label lblStatus;

    @FXML private TextField txtLedgerName;
    @FXML private ComboBox<AccountGroup> cmbGroup;
    @FXML private TextField txtOpeningBalance;
    @FXML private ComboBox<DrCr> cmbDrCr;
    @FXML private TextField txtGstin;
    @FXML private TextField txtStateCode;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        colLedgerName.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));
        colGroup.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));
        colBalance.setCellValueFactory(c -> new SimpleStringProperty(
                IndianCurrencyFormatter.formatWithDrCr(c.getValue().currentBalance(), c.getValue().currentBalanceType())));
        colBalance.getStyleClass().add("money-cell");
        colGstin.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().gstin() == null ? "-" : c.getValue().gstin()));

        cmbDrCr.setItems(FXCollections.observableArrayList(DrCr.DR, DrCr.CR));
        cmbDrCr.getSelectionModel().select(DrCr.DR);

        cmbGroup.setConverter(new StringConverter<>() {
            @Override
            public String toString(AccountGroup g) {
                return g == null ? "" : g.name();
            }

            @Override
            public AccountGroup fromString(String s) {
                return null;
            }
        });

        cmbGroup.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                cmbDrCr.getSelectionModel().select(newVal.nature().getNormalBalance());
            }
        });

        txtSearchLedger.textProperty().addListener((obs, oldVal, newVal) -> filterLedgers(newVal));
        onRefresh();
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
        cmbGroup.setItems(FXCollections.observableArrayList(groups));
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
    private void onCreateLedger() {
        Optional<AccountMasterService> serviceOpt = context.createAccountMasterService();
        if (serviceOpt.isEmpty()) {
            lblStatus.setText("Open or create a company first (F1 or Alt+F3).");
            return;
        }
        AccountGroup group = cmbGroup.getValue();
        if (group == null) {
            lblStatus.setText("Select an Account Group.");
            return;
        }
        try {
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
        } catch (Exception ex) {
            lblStatus.setText("Error: " + ex.getMessage());
        }
    }
}

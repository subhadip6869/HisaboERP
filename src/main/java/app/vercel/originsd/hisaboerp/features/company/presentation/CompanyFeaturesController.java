package app.vercel.originsd.hisaboerp.features.company.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.statutory.domain.GstinValidator;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * Controller for the categorized 3-section Company Features (F11) dialog.
 */
public class CompanyFeaturesController {

    @FXML private Label lblTitle;
    @FXML private CheckBox chkBillByBill;
    @FXML private CheckBox chkCostCentres;
    @FXML private CheckBox chkCreditLimit;
    @FXML private CheckBox chkBankingBrs;

    @FXML private CheckBox chkEnableInventory;
    @FXML private VBox boxInventorySubOptions;
    @FXML private CheckBox chkIntegrateAccounts;
    @FXML private CheckBox chkMultipleGodowns;
    @FXML private CheckBox chkAlternateUnits;
    @FXML private CheckBox chkSeparateDiscount;
    @FXML private CheckBox chkBlockNegativeStock;

    @FXML private CheckBox chkEnableGst;
    @FXML private VBox boxGstConfig;
    @FXML private TextField txtGstin;
    @FXML private ComboBox<String> cmbGstRegType;
    @FXML private ComboBox<String> cmbGstPeriodicity;
    @FXML private TextField txtStateCode;
    @FXML private TextField txtStateName;

    @FXML private CheckBox chkEnableTds;
    @FXML private VBox boxTdsConfig;
    @FXML private TextField txtTdsTan;
    @FXML private ComboBox<String> cmbTdsDeductorType;

    @FXML private Label lblError;
    @FXML private Button btnCancel;
    @FXML private Button btnSave;

    private ApplicationContext context;
    private Stage stage;

    public void initializeContext(ApplicationContext context, Stage stage, CompanyProfile profile) {
        this.context = context;
        this.stage = stage;
        lblTitle.setText("Company Features (F11) — " + profile.name());

        cmbGstRegType.setItems(FXCollections.observableArrayList("Regular", "Composition"));
        cmbGstPeriodicity.setItems(FXCollections.observableArrayList("Monthly", "Quarterly"));
        cmbTdsDeductorType.setItems(FXCollections.observableArrayList("Company", "Individual/HUF"));

        CompanyFeatures f = CompanyFeatures.fromProfile(profile);
        chkBillByBill.setSelected(f.enableBillByBill());
        chkCostCentres.setSelected(f.enableCostCentres());
        chkCreditLimit.setSelected(f.enableCreditLimitChecks());
        chkBankingBrs.setSelected(f.enableBankingBrs());

        chkEnableInventory.setSelected(f.enableInventory());
        chkIntegrateAccounts.setSelected(f.integrateAccountsWithInventory());
        chkMultipleGodowns.setSelected(f.enableMultipleGodowns());
        chkAlternateUnits.setSelected(f.enableAlternateUnits());
        chkSeparateDiscount.setSelected(f.enableSeparateDiscountCol());
        chkBlockNegativeStock.setSelected(f.blockNegativeStock());

        chkEnableGst.setSelected(f.enableGst());
        txtGstin.setText(f.gstin() == null ? "" : f.gstin());
        cmbGstRegType.setValue(f.gstRegType());
        cmbGstPeriodicity.setValue(f.gstPeriodicity());
        txtStateCode.setText(f.stateCode());
        txtStateName.setText(f.stateName());

        chkEnableTds.setSelected(f.enableTds());
        txtTdsTan.setText(f.tdsTan() == null ? "" : f.tdsTan());
        cmbTdsDeductorType.setValue(f.tdsDeductorType());

        chkEnableInventory.selectedProperty().addListener((obs, o, n) -> syncSubStates());
        chkEnableGst.selectedProperty().addListener((obs, o, n) -> syncSubStates());
        chkEnableTds.selectedProperty().addListener((obs, o, n) -> syncSubStates());
        txtGstin.textProperty().addListener((obs, o, n) -> autoDeriveStateFromGstin(n));

        syncSubStates();
        installTooltips();
    }

    private void syncSubStates() {
        boolean invOn = chkEnableInventory.isSelected();
        boxInventorySubOptions.setDisable(!invOn);

        boolean gstOn = chkEnableGst.isSelected();
        boxGstConfig.setVisible(gstOn);
        boxGstConfig.setManaged(gstOn);

        boolean tdsOn = chkEnableTds.isSelected();
        boxTdsConfig.setVisible(tdsOn);
        boxTdsConfig.setManaged(tdsOn);
    }

    private void autoDeriveStateFromGstin(String gstin) {
        if (gstin == null || gstin.trim().length() < 15) {
            return;
        }
        var parsed = GstinValidator.inspect(gstin);
        if (parsed.formatValid()) {
            txtStateCode.setText(parsed.stateCode());
            if (parsed.stateName() != null && !parsed.stateName().isBlank()) {
                txtStateName.setText(parsed.stateName());
            }
        }
    }

    private void installTooltips() {
        TooltipHelper.install(chkBillByBill, "Track invoice-wise Pending Receivables/Payables and Ageing reports");
        TooltipHelper.install(chkCostCentres, "Allocate income and expense ledger lines across Cost Centres");
        TooltipHelper.install(chkCreditLimit, "Warn or block Sales Invoices when a Party exceeds its configured Credit Limit");
        TooltipHelper.install(chkBankingBrs, "Enable Bank Reconciliation (BRS) and bank instrument allocation popovers");

        TooltipHelper.install(chkEnableInventory, "Master switch for Stock Items, Stock Journal, and Item Invoices");
        TooltipHelper.install(chkIntegrateAccounts, "Include Opening & Closing Stock automatically in Trading P&L and Balance Sheet");
        TooltipHelper.install(chkMultipleGodowns, "Enable multiple Godowns/Warehouses and the Godown column on invoices");
        TooltipHelper.install(chkAlternateUnits, "Allow Alternate Unit conversion rules and unit switching on invoices");
        TooltipHelper.install(chkSeparateDiscount, "Show the Discount % column on Sales and Purchase Item Invoices");
        TooltipHelper.install(chkBlockNegativeStock, "Strictly prevent saving Sales/Outward vouchers when stock goes negative");

        TooltipHelper.install(chkEnableGst, "Enable CGST/SGST/IGST calculations, GSTIN validation, and GSTR-1/3B returns");
        TooltipHelper.installOnTextField(txtGstin, "15-character Company GSTIN (auto-derives State Code & State Name)");
        TooltipHelper.install(chkEnableTds, "Enable Tax Deducted at Source (TDS) sections, 206AA 20% rule, and TDS Challan summary");
        TooltipHelper.installOnTextField(txtTdsTan, "10-character Company TAN (e.g., DELM12345E)");

        TooltipHelper.installWithShortcut(btnSave, "Save Company Features", "Ctrl+A", "Persist changes and update all open screens live");
        TooltipHelper.installWithShortcut(btnCancel, "Cancel", "Esc", "Discard changes and close dialog");
    }

    @FXML
    public void onSave() {
        try {
            CompanyFeatures updated = new CompanyFeatures(
                    chkBillByBill.isSelected(),
                    chkCostCentres.isSelected(),
                    chkCreditLimit.isSelected(),
                    chkBankingBrs.isSelected(),
                    chkEnableInventory.isSelected(),
                    chkIntegrateAccounts.isSelected(),
                    chkMultipleGodowns.isSelected(),
                    chkAlternateUnits.isSelected(),
                    chkSeparateDiscount.isSelected(),
                    chkBlockNegativeStock.isSelected(),
                    chkEnableGst.isSelected(),
                    txtGstin.getText(),
                    cmbGstRegType.getValue(),
                    txtStateCode.getText(),
                    txtStateName.getText(),
                    cmbGstPeriodicity.getValue(),
                    chkEnableTds.isSelected(),
                    txtTdsTan.getText(),
                    cmbTdsDeductorType.getValue()
            );
            context.getCompanyService().updateCompanyFeatures(updated);
            stage.close();
        } catch (Exception ex) {
            lblError.setText(ex.getMessage());
        }
    }

    @FXML
    public void onCancel() {
        stage.close();
    }
}

package app.vercel.originsd.hisaboerp.features.io.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.application.AccountMasterService;
import app.vercel.originsd.hisaboerp.features.inventory.application.InventoryMasterService;
import app.vercel.originsd.hisaboerp.features.io.application.LocalXmlSyncClient;
import app.vercel.originsd.hisaboerp.features.io.application.XmlDataExchangeService;
import app.vercel.originsd.hisaboerp.features.io.application.XmlDataExchangeService.ImportSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.application.VoucherService;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Controller for XML Import/Export, localhost:9000 sync, and the built-in Step-by-Step Migration Guide.
 */
public class DataExchangeController implements ViewLifecycle {

    private static final String BUILT_IN_GUIDE = """
            HISABOERP STEP-BY-STEP DATA MIGRATION & BACKUP GUIDE
            ===================================================

            A. HANDLING PROPRIETARY BINARY BACKUPS (TBK900 / .900 FILES)
            - Legacy .900 / TBK900 backup files use a proprietary binary format and cannot be read directly.
            - Step 1: Open Tally ERP 9 and restore the .900 / TBK900 backup inside Tally (Alt+F3 -> Restore).
            - Step 2: Open the restored company and export its data as standard XML files (see Section B).

            B. EXPORTING MASTERS & VOUCHERS FROM TALLY ERP 9 AS XML
            1. Export Masters (Master.xml):
               Gateway of Tally -> Display -> List of Accounts -> Alt+E (Export) -> Format: XML -> Output File: Master.xml
            2. Export Vouchers (DayBook.xml):
               Gateway of Tally -> Display -> Day Book -> Alt+F2 (Set Full Period, e.g. 01-04-2025 to 31-03-2026) -> Alt+E (Export) -> Format: XML -> Output File: DayBook.xml

            C. IMPORTING INTO HISABOERP (ORDER MATTERS!)
            1. Open or create your target company in HisaboERP (F1 or Alt+F3).
            2. Always import Master.xml FIRST (click 'Import Master.xml...') so all Account Groups and Ledgers exist.
            3. Next, import DayBook.xml SECOND (click 'Import DayBook.xml...').
            4. Review the Validation & Execution Log below for imported counts and any skipped/unbalanced entries.

            D. EXPORTING A COMPANY FROM HISABOERP TO XML
            1. Open your active company in HisaboERP.
            2. Click 'Export Master.xml...' to generate a Tally-compatible Masters envelope.
            3. Click 'Export DayBook.xml...' to generate a Tally-compatible DayBook Vouchers envelope.

            E. IMPORTING HISABOERP XML BACK INTO TALLY ERP 9
            1. In Tally ERP 9, open the destination company.
            2. Gateway of Tally -> Import Data -> Masters -> select Master.xml.
            3. Gateway of Tally -> Import Data -> Vouchers -> select DayBook.xml.

            F. ENABLING LOCAL XML SERVER ON PORT 9000 (100% OFFLINE SYNC)
            1. In Tally ERP 9: F12 (Configure) -> Advanced Configuration -> Client/Server Configuration.
            2. Set 'Tally is acting as' = Both (or Server) and Port = 9000.
            3. Restart Tally ERP 9 and use http://localhost:9000 in HisaboERP's Local Sync panel.
            """;

    @FXML private TextField txtEndpoint;
    @FXML private TextArea txtLog;
    @FXML private TextArea txtMigrationGuide;

    private ApplicationContext context;

    public void initializeContext(ApplicationContext context) {
        this.context = context;
        txtMigrationGuide.setText(BUILT_IN_GUIDE);
        TooltipHelper.installOnTextField(txtLog, "XML import/export status log");
    }

    @FXML
    private void onImportAuto() {
        Optional<AccountMasterService> acctOpt = context.createAccountMasterService();
        Optional<InventoryMasterService> invOpt = context.createInventoryMasterService();
        Optional<VoucherService> vchOpt = context.createVoucherService();
        if (acctOpt.isEmpty() || vchOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        File file = pickXmlFile("Select Tally / HisaboERP XML File", false);
        if (file == null) return;
        try {
            ImportSummary summary = XmlDataExchangeService.importAutoXml(
                    file.toPath(), acctOpt.get(), invOpt.orElse(null), vchOpt.get());
            txtLog.appendText("Auto XML Import: " + summary.importedCount() + " imported, "
                    + summary.skippedCount() + " skipped.\n");
            summary.logs().forEach(l -> txtLog.appendText("  " + l + "\n"));
        } catch (Exception ex) {
            txtLog.appendText("Import error: " + ex.getMessage() + "\n");
        }
    }

    @FXML
    private void onImportMasters() {
        Optional<AccountMasterService> acctOpt = context.createAccountMasterService();
        Optional<InventoryMasterService> invOpt = context.createInventoryMasterService();
        if (acctOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        File file = pickXmlFile("Select Master.xml", false);
        if (file == null) return;
        try {
            ImportSummary summary = XmlDataExchangeService.importMastersXml(
                    file.toPath(), acctOpt.get(), invOpt.orElse(null));
            txtLog.appendText("Master.xml Import: " + summary.importedCount() + " imported, "
                    + summary.skippedCount() + " skipped.\n");
            summary.logs().forEach(l -> txtLog.appendText("  " + l + "\n"));
        } catch (Exception ex) {
            txtLog.appendText("Import error: " + ex.getMessage() + "\n");
        }
    }

    @FXML
    private void onImportDayBook() {
        Optional<AccountMasterService> acctOpt = context.createAccountMasterService();
        Optional<InventoryMasterService> invOpt = context.createInventoryMasterService();
        Optional<VoucherService> vchOpt = context.createVoucherService();
        if (acctOpt.isEmpty() || vchOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        File file = pickXmlFile("Select DayBook.xml", false);
        if (file == null) return;
        try {
            ImportSummary summary = XmlDataExchangeService.importDayBookXml(
                    file.toPath(), acctOpt.get(), invOpt.orElse(null), vchOpt.get());
            txtLog.appendText("DayBook.xml Import: " + summary.importedCount() + " imported, "
                    + summary.skippedCount() + " skipped.\n");
            summary.logs().forEach(l -> txtLog.appendText("  " + l + "\n"));
        } catch (Exception ex) {
            txtLog.appendText("Import error: " + ex.getMessage() + "\n");
        }
    }

    @FXML
    private void onExportMasters() {
        Optional<AccountMasterService> acctOpt = context.createAccountMasterService();
        if (acctOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        File file = pickXmlFile("Save Master.xml", true, "Master.xml");
        if (file == null) return;
        AccountMasterService acct = acctOpt.get();
        XmlDataExchangeService.exportMastersXml(acct.listAllGroups(), acct.listActiveLedgers(), file.toPath());
        txtLog.appendText("Exported Master.xml to " + file.getAbsolutePath() + "\n");
    }

    @FXML
    private void onExportDayBook() {
        Optional<VoucherService> vchOpt = context.createVoucherService();
        if (vchOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        File file = pickXmlFile("Save DayBook.xml", true, "DayBook.xml");
        if (file == null) return;
        var vouchers = vchOpt.get().listVouchersByDateRange(LocalDate.of(2000, 1, 1), LocalDate.of(2099, 12, 31));
        XmlDataExchangeService.exportDayBookXml(vouchers, file.toPath());
        txtLog.appendText("Exported DayBook.xml (" + vouchers.size() + " vouchers) to " + file.getAbsolutePath() + "\n");
    }

    @FXML
    private void onSyncLocalServer() {
        Optional<AccountMasterService> acctOpt = context.createAccountMasterService();
        if (acctOpt.isEmpty()) {
            txtLog.appendText("Open or create a company first (F1).\n");
            return;
        }
        try {
            File temp = Files.createTempFile("hisabo-sync-", ".xml").toFile();
            temp.deleteOnExit();
            AccountMasterService acct = acctOpt.get();
            XmlDataExchangeService.exportMastersXml(acct.listAllGroups(), acct.listActiveLedgers(), temp.toPath());
            String payload = Files.readString(temp.toPath());
            String response = new LocalXmlSyncClient().sendXmlEnvelope(txtEndpoint.getText().trim(), payload);
            txtLog.appendText("Local Sync Response:\n" + response + "\n");
        } catch (Exception ex) {
            txtLog.appendText("Local Sync Error: " + ex.getMessage() + "\n");
        }
    }

    private File pickXmlFile(String title, boolean save) {
        return pickXmlFile(title, save, null);
    }

    private File pickXmlFile(String title, boolean save, String initialName) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        if (initialName != null) {
            chooser.setInitialFileName(initialName);
        }
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("XML Files (*.xml)", "*.xml"));
        return save
                ? chooser.showSaveDialog(txtLog.getScene().getWindow())
                : chooser.showOpenDialog(txtLog.getScene().getWindow());
    }
}

package app.vercel.originsd.hisaboerp.features.reports.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyFeatures;
import app.vercel.originsd.hisaboerp.core.accounting.FinancialYear;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.keyboard.SearchableComboBoxSupport;
import app.vercel.originsd.hisaboerp.core.navigation.ViewLifecycle;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.io.application.ExcelReportExporter;
import app.vercel.originsd.hisaboerp.features.io.application.PdfReportExporter;
import app.vercel.originsd.hisaboerp.features.reports.application.ReportService;
import app.vercel.originsd.hisaboerp.features.reports.domain.DrillDownTarget;
import app.vercel.originsd.hisaboerp.features.reports.domain.OpenReportDrillDownEvent;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.OpenVoucherForAlterEvent;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import app.vercel.originsd.hisaboerp.shared.ui.TableTooltipSupport;
import app.vercel.originsd.hisaboerp.shared.ui.TooltipHelper;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Controller for Trial Balance, Balance Sheet, P&L, Day Book, Ledger Statement, and GSTR-1/3B
 * with Enter drill-down and PDF/Excel export.
 */
public class ReportsController implements ViewLifecycle {

    @FXML private ComboBox<ReportType> cmbReportType;
    @FXML private Label lblLedgerFilter;
    @FXML private ComboBox<Ledger> cmbLedger;
    @FXML private DatePicker dpFrom;
    @FXML private DatePicker dpTo;
    @FXML private TableView<ReportRow> tblReport;
    @FXML private TableColumn<ReportRow, String> colParticulars;
    @FXML private TableColumn<ReportRow, String> colCategory;
    @FXML private TableColumn<ReportRow, String> colDebit;
    @FXML private TableColumn<ReportRow, String> colCredit;
    @FXML private Label lblTotalDr;
    @FXML private Label lblTotalCr;
    @FXML private Label lblSummary;

    private ApplicationContext context;
    private ReportResult currentResult;
    private Long selectedStockItemId;

    public void initializeContext(ApplicationContext context, ReportType initialType) {
        initializeContext(context, initialType, null, null, null);
    }

    public void initializeContext(
            ApplicationContext context,
            ReportType initialType,
            Long initialLedgerId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        this.context = context;
        this.selectedStockItemId = initialType == ReportType.ITEM_STOCK_LEDGER ? initialLedgerId : null;

        refreshAvailableReportTypes(initialType != null ? initialType : ReportType.TRIAL_BALANCE);
        cmbReportType.valueProperty().addListener((obs, o, n) -> {
            updateReportChrome(n);
            onGenerate();
        });
        updateReportChrome(cmbReportType.getValue());

        FinancialYear fy = FinancialYear.current();
        dpFrom.setValue(fromDate != null ? fromDate : fy.getStartDate());
        dpTo.setValue(toDate != null ? toDate : fy.getEndDate());

        SearchableComboBoxSupport.install(cmbLedger, l -> l.name() + " (" + l.groupName() + ")");
        refreshLedgerOptions(initialLedgerId);

        colParticulars.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().particulars()));
        colCategory.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category()));
        colDebit.setCellValueFactory(c -> new SimpleStringProperty(
                MoneyUtils.isZero(c.getValue().debitAmount()) ? "" : IndianCurrencyFormatter.format(c.getValue().debitAmount())));
        colDebit.getStyleClass().add("money-cell");
        colCredit.setCellValueFactory(c -> new SimpleStringProperty(
                MoneyUtils.isZero(c.getValue().creditAmount()) ? "" : IndianCurrencyFormatter.format(c.getValue().creditAmount())));
        colCredit.getStyleClass().add("money-cell");

        tblReport.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                drillDownSelected();
            }
        });
        tblReport.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                drillDownSelected();
                event.consume();
            }
        });

        TableTooltipSupport.enableCellTooltips(tblReport);
        TooltipHelper.bindDynamicValue(cmbReportType, "Select Financial or Statutory Report");
        TooltipHelper.bindDynamicValue(cmbLedger, "Select Ledger for Ledger Statement");
        TooltipHelper.bindDynamicText(lblSummary);
        TooltipHelper.bindDynamicText(lblTotalDr);
        TooltipHelper.bindDynamicText(lblTotalCr);
        onGenerate();
    }

    @Override
    public void onShow() {
        refreshAvailableReportTypes(cmbReportType.getValue());
        Long currentLedgerId = cmbLedger.getValue() != null ? cmbLedger.getValue().id() : null;
        refreshLedgerOptions(currentLedgerId);
        onGenerate();
    }

    private void refreshAvailableReportTypes(ReportType preferred) {
        CompanyFeatures f = context.getActiveSession()
                .map(s -> CompanyFeatures.fromProfile(s.getProfile()))
                .orElse(CompanyFeatures.defaults());
        List<ReportType> allowed = java.util.Arrays.stream(ReportType.values())
                .filter(t -> switch (t) {
                    case STOCK_SUMMARY, ITEM_STOCK_LEDGER -> f.enableInventory();
                    case COST_CENTRE_SUMMARY -> f.enableCostCentres();
                    case BILLS_RECEIVABLE_AGEING, BILLS_PAYABLE_AGEING -> f.enableBillByBill();
                    case GSTR_1, GSTR1_HSN_SUMMARY, GSTR_3B -> f.enableGst();
                    case TDS_PAYABLE_SUMMARY -> f.enableTds();
                    default -> true;
                })
                .toList();
        cmbReportType.setItems(FXCollections.observableArrayList(allowed));
        if (preferred != null && allowed.contains(preferred)) {
            cmbReportType.setValue(preferred);
        } else if (!allowed.isEmpty()) {
            cmbReportType.setValue(allowed.getFirst());
        }
    }

    private void refreshLedgerOptions(Long preferredLedgerId) {
        context.createAccountMasterService().ifPresent(acct -> {
            SearchableComboBoxSupport.setItems(cmbLedger, acct.listActiveLedgers());
            if (preferredLedgerId != null) {
                cmbLedger.getItems().stream()
                        .filter(l -> l.id() == preferredLedgerId)
                        .findFirst()
                        .ifPresent(cmbLedger::setValue);
            }
            if (cmbLedger.getValue() == null && !cmbLedger.getItems().isEmpty()) {
                cmbLedger.getSelectionModel().selectFirst();
            }
        });
    }

    private void updateReportChrome(ReportType type) {
        if (type == null) return;
        boolean showLedger = type == ReportType.LEDGER_STATEMENT;
        lblLedgerFilter.setVisible(showLedger);
        lblLedgerFilter.setManaged(showLedger);
        cmbLedger.setVisible(showLedger);
        cmbLedger.setManaged(showLedger);

        switch (type) {
            case TRIAL_BALANCE -> {
                colParticulars.setText("Ledger / Account");
                colCategory.setText("Under Group");
                colDebit.setText("Closing Debit (₹)");
                colCredit.setText("Closing Credit (₹)");
            }
            case PROFIT_AND_LOSS -> {
                colParticulars.setText("Income / Expense Ledger");
                colCategory.setText("Group");
                colDebit.setText("Expenses (₹)");
                colCredit.setText("Incomes (₹)");
            }
            case BALANCE_SHEET -> {
                colParticulars.setText("Asset / Liability Ledger");
                colCategory.setText("Group");
                colDebit.setText("Assets (₹)");
                colCredit.setText("Liabilities (₹)");
            }
            case DAY_BOOK -> {
                colParticulars.setText("Date & Voucher No.");
                colCategory.setText("Voucher Type & Status");
                colDebit.setText("Amount (₹)");
                colCredit.setText("-");
            }
            case LEDGER_STATEMENT -> {
                colParticulars.setText("Date & Voucher No.");
                colCategory.setText("Voucher Type");
                colDebit.setText("Debit (₹)");
                colCredit.setText("Credit (₹)");
            }
            case STOCK_SUMMARY -> {
                colParticulars.setText("Stock Item (Unit)");
                colCategory.setText("Group | Op / In / Out / Avg Cost");
                colDebit.setText("Closing Qty");
                colCredit.setText("Closing Value (₹)");
            }
            case ITEM_STOCK_LEDGER -> {
                colParticulars.setText("Date & Voucher No.");
                colCategory.setText("Movement | Rate & Value");
                colDebit.setText("Inward Qty");
                colCredit.setText("Outward Qty");
            }
            case GSTR1_HSN_SUMMARY -> {
                colParticulars.setText("HSN / SAC (UQC)");
                colCategory.setText("Qty | IGST / CGST / SGST / Cess");
                colDebit.setText("Taxable Value (₹)");
                colCredit.setText("Total Value (₹)");
            }
            case COST_CENTRE_SUMMARY -> {
                colParticulars.setText("Cost Centre");
                colCategory.setText("Category & Net Surplus/Deficit");
                colDebit.setText("Expense / Dr (₹)");
                colCredit.setText("Income / Cr (₹)");
            }
            case BILLS_RECEIVABLE_AGEING, BILLS_PAYABLE_AGEING -> {
                colParticulars.setText("Party — Bill Ref");
                colCategory.setText("Bill Date & Ageing Bucket");
                colDebit.setText("Receivable (₹)");
                colCredit.setText("Payable (₹)");
            }
            case TDS_PAYABLE_SUMMARY -> {
                colParticulars.setText("Deductee & Voucher");
                colCategory.setText("Section, Rate, PAN & Status");
                colDebit.setText("Gross Amount (₹)");
                colCredit.setText("TDS Deducted (₹)");
            }
            case GSTR_1, GSTR_3B -> {
                colParticulars.setText("Invoice Date & No.");
                colCategory.setText("Supply Type & POS");
                colDebit.setText("Inward / Purchase (₹)");
                colCredit.setText("Outward / Sales (₹)");
            }
        }
    }

    @FXML
    private void onGenerate() {
        Optional<ReportService> serviceOpt = context.createReportService();
        if (serviceOpt.isEmpty()) {
            lblSummary.setText("Open or create a company first (F1).");
            tblReport.setItems(FXCollections.emptyObservableList());
            return;
        }
        LocalDate from = dpFrom.getValue() != null ? dpFrom.getValue() : FinancialYear.current().getStartDate();
        LocalDate to = dpTo.getValue() != null ? dpTo.getValue() : FinancialYear.current().getEndDate();
        Long targetId = cmbReportType.getValue() == ReportType.ITEM_STOCK_LEDGER
                ? selectedStockItemId
                : (cmbLedger.getValue() != null ? cmbLedger.getValue().id() : null);

        currentResult = serviceOpt.get().generate(
                cmbReportType.getValue(),
                new ReportFilter(from, to, targetId, true)
        );
        tblReport.setItems(FXCollections.observableArrayList(currentResult.rows()));
        lblTotalDr.setText("Total Debit: ₹ " + IndianCurrencyFormatter.format(currentResult.totalDebit()));
        lblTotalCr.setText("Total Credit: ₹ " + IndianCurrencyFormatter.format(currentResult.totalCredit()));
        lblSummary.setText(currentResult.summaryNote());
    }

    private void drillDownSelected() {
        ReportRow row = tblReport.getSelectionModel().getSelectedItem();
        if (row == null || row.drillDownEntityId() == null) {
            return;
        }
        if (row.drillDownTarget() == DrillDownTarget.LEDGER_STATEMENT) {
            context.getEventBus().publish(new OpenReportDrillDownEvent(
                    ReportType.LEDGER_STATEMENT,
                    row.drillDownEntityId(),
                    dpFrom.getValue(),
                    dpTo.getValue()
            ));
        } else if (row.drillDownTarget() == DrillDownTarget.ITEM_STOCK_LEDGER) {
            context.getEventBus().publish(new OpenReportDrillDownEvent(
                    ReportType.ITEM_STOCK_LEDGER,
                    row.drillDownEntityId(),
                    dpFrom.getValue(),
                    dpTo.getValue()
            ));
        } else if (row.drillDownTarget() == DrillDownTarget.VOUCHER) {
            context.getEventBus().publish(new OpenVoucherForAlterEvent(row.drillDownEntityId()));
        }
    }

    @FXML
    private void onExportPdf() {
        if (currentResult == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Report as PDF");
        chooser.setInitialFileName(currentResult.type().name().toLowerCase() + ".pdf");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF Document (*.pdf)", "*.pdf"));
        File file = chooser.showSaveDialog(tblReport.getScene().getWindow());
        if (file == null) return;
        String companyName = context.getActiveSession().map(s -> s.getProfile().name()).orElse("HisaboERP");
        PdfReportExporter.export(currentResult, companyName, file.toPath());
        lblSummary.setText("Exported PDF to " + file.getName());
    }

    @FXML
    private void onExportExcel() {
        if (currentResult == null) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Report as Excel");
        chooser.setInitialFileName(currentResult.type().name().toLowerCase() + ".xlsx");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Workbook (*.xlsx)", "*.xlsx"));
        File file = chooser.showSaveDialog(tblReport.getScene().getWindow());
        if (file == null) return;
        String companyName = context.getActiveSession().map(s -> s.getProfile().name()).orElse("HisaboERP");
        ExcelReportExporter.export(currentResult, companyName, file.toPath());
        lblSummary.setText("Exported Excel to " + file.getName());
    }
}

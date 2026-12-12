package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.app.ApplicationContext;
import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.infrastructure.VoucherPdfExporter;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.awt.Desktop;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Lightweight Print Preview & PDF export modal (Alt+P / F12 Print Immediately After Save).
 */
public final class VoucherPrintPreviewDialog {

    private VoucherPrintPreviewDialog() {
    }

    public static void showAndWait(
            ApplicationContext context,
            Window owner,
            Node returnFocusTarget,
            Voucher voucher
    ) {
        if (voucher == null) {
            return;
        }
        if (returnFocusTarget != null) {
            context.getFocusStack().push(returnFocusTarget);
        }

        CompanyProfile company = context.getActiveSession().map(s -> s.getProfile()).orElse(null);

        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Voucher Print Preview — " + voucher.voucherTypeCode().getDisplayName() + " #" + voucher.voucherNumber());
        HisaboApplication.loadAppIcon().ifPresent(dialog.getIcons()::add);

        TextArea preview = new TextArea(buildTextPreview(voucher, company));
        preview.setEditable(false);
        preview.getStyleClass().add("calculator-output");
        preview.setPrefSize(620, 400);
        VBox.setVgrow(preview, Priority.ALWAYS);

        Label lblStatus = new Label();
        lblStatus.getStyleClass().add("secondary-text");

        Button btnOpenPdf = new Button("Open PDF");
        btnOpenPdf.getStyleClass().add("brand-primary-btn");
        btnOpenPdf.setOnAction(e -> {
            try {
                Path tempPdf = Files.createTempFile("hisabo-voucher-" + voucher.voucherNumber() + "-", ".pdf");
                VoucherPdfExporter.export(voucher, company, tempPdf);
                lblStatus.setText("PDF exported: " + tempPdf);
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(tempPdf.toFile());
                }
            } catch (Exception ex) {
                lblStatus.setText("PDF preview note: " + ex.getMessage());
            }
        });

        Button btnSavePdf = new Button("Save PDF As...");
        btnSavePdf.getStyleClass().add("top-icon-btn");
        btnSavePdf.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Save Voucher PDF");
            fc.setInitialFileName(voucher.voucherTypeCode().name().toLowerCase() + "-" + voucher.voucherNumber() + ".pdf");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF Files", "*.pdf"));
            File chosen = fc.showSaveDialog(dialog);
            if (chosen != null) {
                VoucherPdfExporter.export(voucher, company, chosen.toPath());
                lblStatus.setText("Saved PDF to " + chosen.getAbsolutePath());
            }
        });

        Button btnClose = new Button("Close (Esc)");
        btnClose.getStyleClass().add("top-icon-btn");
        btnClose.setOnAction(e -> dialog.close());

        HBox actions = new HBox(8, lblStatus, new Region(), btnSavePdf, btnOpenPdf, btnClose);
        HBox.setHgrow(actions.getChildren().get(1), Priority.ALWAYS);

        VBox root = new VBox(10, preview, actions);
        root.setPadding(new Insets(14));

        Scene scene = new Scene(root);
        context.getThemeManager().applyThemeToScene(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                dialog.close();
                event.consume();
            }
        });

        dialog.setScene(scene);
        dialog.sizeToScene();
        dialog.setOnHidden(e -> context.getFocusStack().popAndRestore());
        dialog.showAndWait();
    }

    private static String buildTextPreview(Voucher v, CompanyProfile company) {
        StringBuilder sb = new StringBuilder();
        sb.append(company != null ? company.name() : "HisaboERP").append("\n");
        if (company != null && company.gstin() != null && !company.gstin().isBlank()) {
            sb.append("GSTIN: ").append(company.gstin()).append("  |  State: ").append(company.stateName()).append("\n");
        }
        sb.append("==================================================================\n");
        sb.append(v.voucherTypeCode().getDisplayName().toUpperCase())
                .append(" VOUCHER   No: #").append(v.voucherNumber())
                .append("   Date: ").append(v.voucherDate()).append("\n");
        if (v.referenceNo() != null && !v.referenceNo().isBlank()) {
            sb.append("Reference: ").append(v.referenceNo()).append("\n");
        }
        if (v.partyLedgerName() != null && !v.partyLedgerName().isBlank()) {
            sb.append("Party / Account: ").append(v.partyLedgerName()).append("\n");
        }
        if (v.statutoryAdjustmentReason() != null && !v.statutoryAdjustmentReason().isBlank()) {
            sb.append("Statutory Adjustment: ").append(v.statutoryAdjustmentReason()).append("\n");
        }
        sb.append("------------------------------------------------------------------\n");
        for (VoucherEntry e : v.entries()) {
            sb.append(String.format("%-4s %-36s %18s\n",
                    e.entryType().getLabel(),
                    e.ledgerName(),
                    "₹ " + IndianCurrencyFormatter.format(e.amount())));
        }
        if (!v.billAllocations().isEmpty()) {
            sb.append("------------------------------------------------------------------\n");
            sb.append("Bill Allocations:\n");
            for (BillAllocation b : v.billAllocations()) {
                sb.append("  • ").append(b.refType().getLabel()).append(" ").append(b.billName())
                        .append(" : ₹ ").append(IndianCurrencyFormatter.formatWithDrCr(b.amount(), b.drCr())).append("\n");
            }
        }
        if (!v.bankAllocations().isEmpty()) {
            sb.append("------------------------------------------------------------------\n");
            sb.append("Bank Details:\n");
            for (BankAllocation bk : v.bankAllocations()) {
                sb.append("  • ").append(bk.transactionType().getDisplayName())
                        .append(bk.instrumentNo() != null ? " #" + bk.instrumentNo() : "")
                        .append(" : ₹ ").append(IndianCurrencyFormatter.format(bk.amount())).append("\n");
            }
        }
        sb.append("------------------------------------------------------------------\n");
        sb.append("Total Amount: ₹ ").append(IndianCurrencyFormatter.format(v.totalAmount())).append("\n");
        if (v.narration() != null && !v.narration().isBlank()) {
            sb.append("Narration: ").append(v.narration()).append("\n");
        }
        sb.append("==================================================================\n");
        return sb.toString();
    }
}

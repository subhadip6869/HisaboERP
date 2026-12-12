package app.vercel.originsd.hisaboerp.features.vouchers.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.company.domain.CompanyProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BankAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.BillAllocation;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Exports a formatted, print-ready A4 PDF for any saved {@link Voucher} using OpenPDF (Alt+P).
 */
public final class VoucherPdfExporter {

    private VoucherPdfExporter() {
    }

    public static void export(Voucher voucher, CompanyProfile company, Path targetPdf) {
        Objects.requireNonNull(voucher, "voucher must not be null");
        Objects.requireNonNull(targetPdf, "targetPdf must not be null");

        try {
            if (targetPdf.getParent() != null) {
                Files.createDirectories(targetPdf.getParent());
            }
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            try (OutputStream out = Files.newOutputStream(targetPdf)) {
                PdfWriter.getInstance(doc, out);
                doc.open();

                Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, new Color(15, 118, 110));
                Font headerBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11, Color.BLACK);
                Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, Color.DARK_GRAY);
                Font thFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE);
                Font tdFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);
                Font tdBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.BLACK);

                String companyName = company != null ? company.name() : "HisaboERP";
                doc.add(new Paragraph(companyName, titleFont));
                if (company != null && company.gstin() != null && !company.gstin().isBlank()) {
                    doc.add(new Paragraph("GSTIN: " + company.gstin() + "  |  State: " + company.stateName(), subFont));
                }
                doc.add(new Paragraph(
                        voucher.voucherTypeCode().getDisplayName() + " Voucher #" + voucher.voucherNumber()
                                + "   |   Date: " + voucher.voucherDate()
                                + (voucher.referenceNo() != null && !voucher.referenceNo().isBlank()
                                ? "   |   Ref: " + voucher.referenceNo() : ""),
                        headerBold
                ));
                if (voucher.partyLedgerName() != null && !voucher.partyLedgerName().isBlank()) {
                    doc.add(new Paragraph("Party / Account: " + voucher.partyLedgerName(), subFont));
                }
                if (voucher.originalInvoiceNo() != null && !voucher.originalInvoiceNo().isBlank()) {
                    doc.add(new Paragraph("Original Invoice: " + voucher.originalInvoiceNo()
                            + (voucher.originalInvoiceDate() != null ? " (" + voucher.originalInvoiceDate() + ")" : "")
                            + (voucher.noteReason() != null ? " — " + voucher.noteReason() : ""), subFont));
                }
                doc.add(new Paragraph(" "));

                if (!voucher.itemLines().isEmpty()) {
                    PdfPTable itemTable = new PdfPTable(new float[]{3.2f, 1.2f, 1.0f, 1.2f, 1.4f, 1.6f});
                    itemTable.setWidthPercentage(100);
                    addHeaderCell(itemTable, "Item / Service", thFont, Element.ALIGN_LEFT);
                    addHeaderCell(itemTable, "HSN/SAC", thFont, Element.ALIGN_LEFT);
                    addHeaderCell(itemTable, "Qty", thFont, Element.ALIGN_RIGHT);
                    addHeaderCell(itemTable, "Rate", thFont, Element.ALIGN_RIGHT);
                    addHeaderCell(itemTable, "GST", thFont, Element.ALIGN_RIGHT);
                    addHeaderCell(itemTable, "Amount (INR)", thFont, Element.ALIGN_RIGHT);

                    for (VoucherItemLine line : voucher.itemLines()) {
                        addCell(itemTable, line.itemName() != null ? line.itemName() : line.ledgerName(), tdFont, Element.ALIGN_LEFT);
                        addCell(itemTable, line.hsnSacCode(), tdFont, Element.ALIGN_LEFT);
                        addCell(itemTable, MoneyUtils.isPositive(line.quantity()) ? MoneyUtils.scaleDisplay(line.quantity()).toPlainString() : "", tdFont, Element.ALIGN_RIGHT);
                        addCell(itemTable, MoneyUtils.isPositive(line.rate()) ? IndianCurrencyFormatter.format(line.rate()) : "", tdFont, Element.ALIGN_RIGHT);
                        addCell(itemTable, MoneyUtils.scaleDisplay(line.gstRate()) + "%", tdFont, Element.ALIGN_RIGHT);
                        addCell(itemTable, IndianCurrencyFormatter.format(line.totalAmount()), tdFont, Element.ALIGN_RIGHT);
                    }
                    doc.add(itemTable);
                    doc.add(new Paragraph(" "));
                }

                if (!voucher.entries().isEmpty()) {
                    PdfPTable acctTable = new PdfPTable(new float[]{1.0f, 4.5f, 1.8f, 1.8f});
                    acctTable.setWidthPercentage(100);
                    addHeaderCell(acctTable, "Dr/Cr", thFont, Element.ALIGN_LEFT);
                    addHeaderCell(acctTable, "Particulars", thFont, Element.ALIGN_LEFT);
                    addHeaderCell(acctTable, "Debit (INR)", thFont, Element.ALIGN_RIGHT);
                    addHeaderCell(acctTable, "Credit (INR)", thFont, Element.ALIGN_RIGHT);

                    for (VoucherEntry e : voucher.entries()) {
                        addCell(acctTable, e.entryType().getLabel(), tdFont, Element.ALIGN_LEFT);
                        addCell(acctTable, e.ledgerName(), tdFont, Element.ALIGN_LEFT);
                        boolean isDr = e.entryType().name().equals("DR");
                        addCell(acctTable, isDr ? IndianCurrencyFormatter.format(e.amount()) : "", tdFont, Element.ALIGN_RIGHT);
                        addCell(acctTable, !isDr ? IndianCurrencyFormatter.format(e.amount()) : "", tdFont, Element.ALIGN_RIGHT);
                    }
                    addCell(acctTable, "", tdBold, Element.ALIGN_LEFT);
                    addCell(acctTable, "TOTAL", tdBold, Element.ALIGN_LEFT);
                    addCell(acctTable, IndianCurrencyFormatter.format(voucher.totalAmount()), tdBold, Element.ALIGN_RIGHT);
                    addCell(acctTable, IndianCurrencyFormatter.format(voucher.totalAmount()), tdBold, Element.ALIGN_RIGHT);
                    doc.add(acctTable);
                }

                if (!voucher.billAllocations().isEmpty()) {
                    doc.add(new Paragraph(" "));
                    doc.add(new Paragraph("Bill-wise Allocations:", tdBold));
                    for (BillAllocation ba : voucher.billAllocations()) {
                        doc.add(new Paragraph("  • " + ba.refType().getLabel() + " | " + ba.billName()
                                + " : ₹ " + IndianCurrencyFormatter.formatWithDrCr(ba.amount(), ba.drCr()), subFont));
                    }
                }

                if (!voucher.bankAllocations().isEmpty()) {
                    doc.add(new Paragraph(" "));
                    doc.add(new Paragraph("Bank Allocations:", tdBold));
                    for (BankAllocation bk : voucher.bankAllocations()) {
                        doc.add(new Paragraph("  • " + bk.transactionType().getDisplayName()
                                + (bk.instrumentNo() != null ? " #" + bk.instrumentNo() : "")
                                + (bk.instrumentDate() != null ? " (" + bk.instrumentDate() + ")" : "")
                                + " : ₹ " + IndianCurrencyFormatter.format(bk.amount()), subFont));
                    }
                }

                if (voucher.narration() != null && !voucher.narration().isBlank()) {
                    doc.add(new Paragraph(" "));
                    doc.add(new Paragraph("Narration: " + voucher.narration(), subFont));
                }

                doc.add(new Paragraph(" "));
                doc.add(new Paragraph("Generated by HisaboERP • OriginSD (originsd.vercel.app)", subFont));
                doc.close();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to export voucher PDF to " + targetPdf, e);
        }
    }

    private static void addHeaderCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(new Color(15, 23, 42));
        cell.setHorizontalAlignment(align);
        cell.setPadding(5);
        table.addCell(cell);
    }

    private static void addCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setHorizontalAlignment(align);
        cell.setPadding(4);
        table.addCell(cell);
    }
}

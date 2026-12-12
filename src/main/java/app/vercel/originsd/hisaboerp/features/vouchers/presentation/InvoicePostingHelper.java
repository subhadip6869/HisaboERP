package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.application.GstTaxCalculator.InvoiceTaxSummary;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared pure helper for Item Invoice and Accounting Invoice controllers:
 * compiles balanced Dr/Cr accounting entries from taxable lines, additional charges,
 * CGST/SGST/IGST splits, and round-off, plus auto-matches tax ledgers.
 */
public final class InvoicePostingHelper {

    private InvoicePostingHelper() {
    }

    public static Ledger findBestTaxLedger(List<Ledger> allLedgers, VoucherParentType type, String taxKeyword) {
        if (allLedgers == null || allLedgers.isEmpty()) return null;
        boolean inputSide = type == VoucherParentType.PURCHASE || type == VoucherParentType.DEBIT_NOTE;
        String preferredPrefix = inputSide ? "input" : "output";
        String kw = taxKeyword.toLowerCase(Locale.ROOT);

        Ledger exactPrefixed = allLedgers.stream()
                .filter(l -> l.name().toLowerCase(Locale.ROOT).contains(preferredPrefix)
                        && l.name().toLowerCase(Locale.ROOT).contains(kw))
                .findFirst().orElse(null);
        if (exactPrefixed != null) return exactPrefixed;

        return allLedgers.stream()
                .filter(l -> "Duties & Taxes".equalsIgnoreCase(l.groupName())
                        && l.name().toLowerCase(Locale.ROOT).contains(kw))
                .findFirst()
                .orElseGet(() -> allLedgers.stream()
                        .filter(l -> l.name().toLowerCase(Locale.ROOT).contains(kw))
                        .findFirst().orElse(null));
    }

    public static Ledger findBestRoundOffLedger(List<Ledger> allLedgers) {
        if (allLedgers == null || allLedgers.isEmpty()) return null;
        return allLedgers.stream()
                .filter(l -> l.name().toLowerCase(Locale.ROOT).contains("round"))
                .findFirst().orElse(null);
    }

    public static void validateNoteReference(
            VoucherParentType type,
            String origInvNo,
            LocalDate origInvDate,
            String noteReason
    ) {
        if (type == VoucherParentType.CREDIT_NOTE || type == VoucherParentType.DEBIT_NOTE) {
            if (origInvNo == null || origInvNo.isBlank()) {
                throw new AccountingValidationException(type.getDisplayName() + " requires Original Invoice Number.");
            }
            if (origInvDate == null) {
                throw new AccountingValidationException(type.getDisplayName() + " requires Original Invoice Date.");
            }
            if (noteReason == null || noteReason.isBlank()) {
                throw new AccountingValidationException(type.getDisplayName() + " requires Reason for Issuing Note.");
            }
        }
    }

    public static List<VoucherEntry> compileInvoiceEntries(
            VoucherParentType type,
            Ledger partyLedger,
            Ledger defaultRevenueOrExpenseLedger,
            List<VoucherItemLine> lines,
            InvoiceTaxSummary summary,
            Ledger cgstLedger,
            Ledger sgstLedger,
            Ledger igstLedger,
            Ledger roundOffLedger
    ) {
        if (partyLedger == null) {
            throw new AccountingValidationException("Select a valid Party Account.");
        }
        if (!MoneyUtils.isPositive(summary.grandTotal())) {
            throw new AccountingValidationException("Invoice grand total must be greater than zero.");
        }

        // Sales & Debit Note debit Party and credit Revenue/Tax; Purchase & Credit Note credit Party and debit Expense/Tax
        boolean partyIsDebit = type == VoucherParentType.SALES || type == VoucherParentType.DEBIT_NOTE;
        DrCr partySide = partyIsDebit ? DrCr.DR : DrCr.CR;
        DrCr counterSide = partySide.opposite();

        List<VoucherEntry> entries = new ArrayList<>();
        int lineNo = 1;

        // 1. Party Ledger (Grand Total)
        entries.add(new VoucherEntry(
                0L, lineNo++, partyLedger.id(), partyLedger.name(),
                partySide, summary.grandTotal(), null, null, null, null
        ));

        // 2. Taxable Revenue/Purchase/Service Ledgers grouped by ledgerId
        Map<Long, BigDecimal> taxableByLedger = new LinkedHashMap<>();
        Map<Long, String> ledgerNames = new LinkedHashMap<>();
        for (VoucherItemLine line : lines) {
            if (line == null || !MoneyUtils.isPositive(line.taxableAmount())) continue;
            long targetLedgerId = line.ledgerId() != null ? line.ledgerId()
                    : (defaultRevenueOrExpenseLedger != null ? defaultRevenueOrExpenseLedger.id() : 0L);
            String targetLedgerName = line.ledgerName() != null ? line.ledgerName()
                    : (defaultRevenueOrExpenseLedger != null ? defaultRevenueOrExpenseLedger.name() : null);
            if (targetLedgerId <= 0) {
                throw new AccountingValidationException("Select a valid Sales / Purchase / Service Ledger.");
            }
            taxableByLedger.merge(targetLedgerId, line.taxableAmount(), MoneyUtils::add);
            ledgerNames.put(targetLedgerId, targetLedgerName);
        }

        for (Map.Entry<Long, BigDecimal> e : taxableByLedger.entrySet()) {
            entries.add(new VoucherEntry(
                    0L, lineNo++, e.getKey(), ledgerNames.get(e.getKey()),
                    counterSide, e.getValue(), null, null, null, null
            ));
        }

        // 3. Tax Ledgers (CGST / SGST / IGST)
        if (MoneyUtils.isPositive(summary.totalCgst())) {
            if (cgstLedger == null) {
                throw new AccountingValidationException("Select a CGST Tax Ledger (or create one with Alt+C).");
            }
            entries.add(new VoucherEntry(0L, lineNo++, cgstLedger.id(), cgstLedger.name(),
                    counterSide, summary.totalCgst(), null, null, null, null));
        }
        if (MoneyUtils.isPositive(summary.totalSgst())) {
            if (sgstLedger == null) {
                throw new AccountingValidationException("Select an SGST Tax Ledger (or create one with Alt+C).");
            }
            entries.add(new VoucherEntry(0L, lineNo++, sgstLedger.id(), sgstLedger.name(),
                    counterSide, summary.totalSgst(), null, null, null, null));
        }
        if (MoneyUtils.isPositive(summary.totalIgst())) {
            if (igstLedger == null) {
                throw new AccountingValidationException("Select an IGST Tax Ledger (or create one with Alt+C).");
            }
            entries.add(new VoucherEntry(0L, lineNo++, igstLedger.id(), igstLedger.name(),
                    counterSide, summary.totalIgst(), null, null, null, null));
        }

        // 4. Round-Off Ledger (if non-zero)
        if (!MoneyUtils.isZero(summary.roundOffAmount())) {
            if (roundOffLedger == null) {
                throw new AccountingValidationException("Select a Round-Off Ledger when Round-Off is non-zero.");
            }
            DrCr roSide = MoneyUtils.isPositive(summary.roundOffAmount()) ? counterSide : partySide;
            entries.add(new VoucherEntry(0L, lineNo, roundOffLedger.id(), roundOffLedger.name(),
                    roSide, summary.roundOffAmount().abs(), null, null, null, null));
        }

        return List.copyOf(entries);
    }
}

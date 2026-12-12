package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator;
import app.vercel.originsd.hisaboerp.core.accounting.DoubleEntryValidator.EntryLine;
import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.Voucher;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherBehaviorProfile;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntry;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Application mapper expanding Express Single-Entry Header Account + line items
 * into strictly balanced {@link VoucherEntry} double-entry records, and reversing
 * compatible saved vouchers back into Single-Entry drafts during Alter.
 */
public final class SingleEntryToDoubleEntryMapper {

    public record SingleEntryLine(long ledgerId, String ledgerName, BigDecimal amount) {
    }

    public record SingleEntryDraft(long headerLedgerId, String headerLedgerName, List<SingleEntryLine> lines) {
    }

    private SingleEntryToDoubleEntryMapper() {
    }

    public static List<VoucherEntry> expand(
            VoucherBehaviorProfile profile,
            long headerLedgerId,
            String headerLedgerName,
            List<SingleEntryLine> lines
    ) {
        Objects.requireNonNull(profile, "profile must not be null");
        if (!profile.supportsSingleEntry()) {
            throw new AccountingValidationException(
                    profile.voucherType().getDisplayName() + " does not support Single-Entry Mode."
            );
        }
        if (headerLedgerId <= 0) {
            throw new AccountingValidationException("Select a valid Header Account first.");
        }
        if (lines == null || lines.isEmpty()) {
            throw new AccountingValidationException("Enter at least one Particulars line with a positive amount.");
        }

        DrCr headerSide = profile.singleEntryHeaderSide();
        DrCr lineSide = profile.singleEntryLineSide();

        BigDecimal total = MoneyUtils.ZERO;
        List<VoucherEntry> result = new ArrayList<>(lines.size() + 1);
        int lineNo = 1;

        for (SingleEntryLine line : lines) {
            if (line == null || line.ledgerId() <= 0) {
                throw new AccountingValidationException("Line " + lineNo + " must reference a valid ledger.");
            }
            if (line.ledgerId() == headerLedgerId) {
                throw new AccountingValidationException(
                        "Line " + lineNo + " cannot use the same account as the Header Account (" + headerLedgerName + ")."
                );
            }
            BigDecimal scaled = MoneyUtils.scaleInternal(line.amount());
            if (!MoneyUtils.isPositive(scaled)) {
                throw new AccountingValidationException("Line " + lineNo + " amount must be greater than zero.");
            }
            total = MoneyUtils.add(total, scaled);
            result.add(new VoucherEntry(
                    0L,
                    lineNo++,
                    line.ledgerId(),
                    line.ledgerName(),
                    lineSide,
                    scaled,
                    null,
                    null,
                    null,
                    null
            ));
        }

        if (!MoneyUtils.isPositive(total)) {
            throw new AccountingValidationException("Total voucher amount must be greater than zero.");
        }

        result.add(new VoucherEntry(
                0L,
                lineNo,
                headerLedgerId,
                headerLedgerName,
                headerSide,
                total,
                null,
                null,
                null,
                null
        ));

        DoubleEntryValidator.validate(result.stream()
                .map(e -> new EntryLine(e.ledgerId(), e.entryType(), e.amount()))
                .toList());

        return List.copyOf(result);
    }

    /**
     * Detects whether a saved voucher cleanly represents a Single-Entry transaction
     * (1 Header Account entry on {@code profile.singleEntryHeaderSide()} balancing 1+ opposite lines).
     */
    public static Optional<SingleEntryDraft> tryExtractSingleEntryDraft(
            Voucher voucher,
            VoucherBehaviorProfile profile
    ) {
        if (voucher == null || profile == null || !profile.supportsSingleEntry()) {
            return Optional.empty();
        }
        List<VoucherEntry> entries = voucher.entries();
        if (entries == null || entries.size() < 2) {
            return Optional.empty();
        }

        DrCr headerSide = profile.singleEntryHeaderSide();
        List<VoucherEntry> headerEntries = entries.stream()
                .filter(e -> e.entryType() == headerSide)
                .toList();
        List<VoucherEntry> detailEntries = entries.stream()
                .filter(e -> e.entryType() != headerSide)
                .toList();

        if (headerEntries.size() != 1 || detailEntries.isEmpty()) {
            return Optional.empty();
        }

        VoucherEntry header = headerEntries.get(0);
        BigDecimal sumDetails = detailEntries.stream()
                .map(VoucherEntry::amount)
                .reduce(MoneyUtils.ZERO, MoneyUtils::add);
        if (!MoneyUtils.equalsMonetary(header.amount(), sumDetails)) {
            return Optional.empty();
        }

        boolean headerAlsoInDetails = detailEntries.stream().anyMatch(e -> e.ledgerId() == header.ledgerId());
        if (headerAlsoInDetails) {
            return Optional.empty();
        }

        List<SingleEntryLine> lines = detailEntries.stream()
                .map(e -> new SingleEntryLine(e.ledgerId(), e.ledgerName(), e.amount()))
                .toList();
        return Optional.of(new SingleEntryDraft(header.ledgerId(), header.ledgerName(), lines));
    }
}

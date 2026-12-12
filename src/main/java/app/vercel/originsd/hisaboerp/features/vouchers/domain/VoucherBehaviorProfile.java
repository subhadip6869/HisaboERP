package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

import java.util.Set;

/**
 * Open/Closed behavioral contract describing how each voucher type behaves across
 * Express Single-Entry Mode and Smart Double-Entry Mode.
 */
public interface VoucherBehaviorProfile {

    VoucherParentType voucherType();

    VoucherEntryMode defaultEntryMode();

    boolean supportsSingleEntry();

    DrCr doubleEntryStartingSide();

    DrCr singleEntryHeaderSide();

    default DrCr singleEntryLineSide() {
        return singleEntryHeaderSide().opposite();
    }

    String singleEntryHeaderLabel();

    String hintText();

    String refPromptText();

    /**
     * Account groups prioritized at the top for Header Account / Counter-Account selection.
     */
    Set<String> prioritizedHeaderGroups();

    /**
     * Account groups strictly allowed (if non-empty) across all lines of this voucher.
     */
    Set<String> strictlyAllowedGroups();

    /**
     * Account groups prioritized at the top for Particulars / line-item ledgers.
     */
    Set<String> prioritizedDetailGroups();
}

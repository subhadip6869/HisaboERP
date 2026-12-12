package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import java.util.Objects;

/**
 * Per-company F12 Voucher Configuration toggles persisted in SQLite {@code voucher_configurations}.
 */
public record VoucherF12Config(
        SideLabelStyle sideLabelStyle,
        boolean showDiscountColumn,
        boolean showGodownColumn,
        boolean enableBillByBill,
        boolean allowCashBankInJournal,
        boolean showBuyerDispatchDetails,
        boolean showCostCentre,
        boolean enableCashDenomination,
        boolean printImmediatelyAfterSave
) {
    public VoucherF12Config {
        if (sideLabelStyle == null) {
            sideLabelStyle = SideLabelStyle.DR_CR;
        }
    }

    public static VoucherF12Config defaults() {
        return new VoucherF12Config(
                SideLabelStyle.DR_CR,
                true,
                true,
                true,
                false,
                false,
                true,
                false,
                false
        );
    }

    public VoucherF12Config withSideLabelStyle(SideLabelStyle style) {
        return new VoucherF12Config(
                Objects.requireNonNull(style),
                showDiscountColumn, showGodownColumn, enableBillByBill,
                allowCashBankInJournal, showBuyerDispatchDetails, showCostCentre,
                enableCashDenomination, printImmediatelyAfterSave
        );
    }

    public VoucherF12Config withAllowCashBankInJournal(boolean allowed) {
        return new VoucherF12Config(
                sideLabelStyle, showDiscountColumn, showGodownColumn, enableBillByBill,
                allowed, showBuyerDispatchDetails, showCostCentre,
                enableCashDenomination, printImmediatelyAfterSave
        );
    }
}

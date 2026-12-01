package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

/**
 * Open/Closed Strategy contract for voucher-type-specific validation and posting rules.
 */
public interface VoucherPostingStrategy {

    VoucherParentType supportedType();

    void validate(Voucher voucher);
}

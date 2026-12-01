package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.events.DomainEvent;

/**
 * Published when drilling down from a report (Day Book, Ledger Statement, GSTR) into a voucher for alteration.
 */
public record OpenVoucherForAlterEvent(long voucherId) implements DomainEvent {
}

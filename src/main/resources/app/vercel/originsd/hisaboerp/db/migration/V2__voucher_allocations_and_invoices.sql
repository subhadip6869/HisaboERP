-- =============================================================================
-- HisaboERP V2 Schema Migration: Specialized Voucher Screens, Allocations & Invoices
-- Organization: OriginSD (https://originsd.vercel.app)
-- =============================================================================

-- 1. Extend Vouchers Header for Mode Hydration, Credit/Debit Note References & Statutory Adjustments
ALTER TABLE vouchers ADD COLUMN entry_mode TEXT;
ALTER TABLE vouchers ADD COLUMN original_invoice_no TEXT;
ALTER TABLE vouchers ADD COLUMN original_invoice_date TEXT;
ALTER TABLE vouchers ADD COLUMN note_reason TEXT;
ALTER TABLE vouchers ADD COLUMN statutory_adjustment_reason TEXT;
ALTER TABLE vouchers ADD COLUMN dispatch_details TEXT;

-- 2. Extend Ledgers for Bill-by-Bill Tracking and Cost Centre Activation
ALTER TABLE ledgers ADD COLUMN bill_wise_enabled INTEGER NOT NULL DEFAULT 0;
ALTER TABLE ledgers ADD COLUMN cost_centres_enabled INTEGER NOT NULL DEFAULT 0;

-- Enable Bill-by-Bill tracking by default for Sundry Debtors and Sundry Creditors
UPDATE ledgers
SET bill_wise_enabled = 1
WHERE group_id IN (
    SELECT id FROM account_groups WHERE name IN ('Sundry Debtors', 'Sundry Creditors')
);

-- 3. Extend Stock Items for Standard Selling/Purchase Rate Defaults
ALTER TABLE stock_items ADD COLUMN standard_rate TEXT NOT NULL DEFAULT '0.0000';

-- 4. Bill-by-Bill Allocations (New Ref, Against Ref, Advance, On Account)
CREATE TABLE IF NOT EXISTS bill_allocations (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id              INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    voucher_entry_id        INTEGER REFERENCES voucher_entries(id) ON DELETE CASCADE,
    ledger_id               INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    ref_type                TEXT    NOT NULL CHECK (ref_type IN ('NEW_REF', 'AGAINST_REF', 'ADVANCE', 'ON_ACCOUNT')),
    bill_name               TEXT    NOT NULL,
    bill_date               TEXT,
    due_date                TEXT,
    dr_cr                   TEXT    NOT NULL CHECK (dr_cr IN ('DR', 'CR')),
    amount                  TEXT    NOT NULL,
    settled_against_bill_id INTEGER REFERENCES bill_allocations(id) ON DELETE SET NULL,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_bill_allocations_voucher ON bill_allocations(voucher_id);
CREATE INDEX IF NOT EXISTS idx_bill_allocations_ledger_bill ON bill_allocations(ledger_id, bill_name);

-- 5. Bank Allocations (Contra / Payment / Receipt Banking Metadata & Cash Denominations)
CREATE TABLE IF NOT EXISTS bank_allocations (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id              INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    voucher_entry_id        INTEGER REFERENCES voucher_entries(id) ON DELETE CASCADE,
    bank_ledger_id          INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    transaction_type        TEXT    NOT NULL CHECK (transaction_type IN (
                                'CASH_DEPOSIT', 'CASH_WITHDRAWAL', 'CHEQUE',
                                'NEFT', 'RTGS', 'IMPS', 'UPI', 'CARD', 'OTHER'
                            )),
    instrument_no           TEXT,
    instrument_date         TEXT,
    favouring_name          TEXT,
    bank_name               TEXT,
    branch_name             TEXT,
    utr_no                  TEXT,
    amount                  TEXT    NOT NULL,
    denomination_json       TEXT,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_bank_allocations_voucher ON bank_allocations(voucher_id);
CREATE INDEX IF NOT EXISTS idx_bank_allocations_ledger ON bank_allocations(bank_ledger_id);

-- 6. Voucher Item / Service / Additional Charge Invoice Lines
CREATE TABLE IF NOT EXISTS voucher_item_lines (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id              INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    line_no                 INTEGER NOT NULL,
    line_kind               TEXT    NOT NULL CHECK (line_kind IN ('ITEM', 'SERVICE', 'CHARGE')),
    stock_item_id           INTEGER REFERENCES stock_items(id) ON DELETE RESTRICT,
    item_name               TEXT,
    ledger_id               INTEGER REFERENCES ledgers(id) ON DELETE RESTRICT,
    godown_id               INTEGER REFERENCES godowns(id) ON DELETE RESTRICT,
    hsn_sac_code            TEXT,
    quantity                TEXT    NOT NULL DEFAULT '0.0000',
    unit_symbol             TEXT,
    rate                    TEXT    NOT NULL DEFAULT '0.0000',
    discount_percent        TEXT    NOT NULL DEFAULT '0.0000',
    taxable_amount          TEXT    NOT NULL DEFAULT '0.0000',
    gst_rate                TEXT    NOT NULL DEFAULT '0.0000',
    cgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    sgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    igst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    cess_amount             TEXT    NOT NULL DEFAULT '0.0000',
    total_amount            TEXT    NOT NULL DEFAULT '0.0000'
);

CREATE INDEX IF NOT EXISTS idx_voucher_item_lines_voucher ON voucher_item_lines(voucher_id);
CREATE INDEX IF NOT EXISTS idx_voucher_item_lines_item ON voucher_item_lines(stock_item_id);

-- 7. Per-Company F12 Voucher Configuration Persistence
CREATE TABLE IF NOT EXISTS voucher_configurations (
    config_key              TEXT    PRIMARY KEY,
    config_value            TEXT    NOT NULL,
    updated_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

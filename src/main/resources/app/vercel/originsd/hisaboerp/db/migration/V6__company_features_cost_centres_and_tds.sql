-- =============================================================================
-- HisaboERP V6: Categorized Company Features, Cost Centre Allocations & TDS
-- =============================================================================

-- 1. Extended Company Features & Statutory Config on company_profile
ALTER TABLE company_profile ADD COLUMN enable_bill_by_bill INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN enable_credit_limit_checks INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN enable_banking_brs INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN integrate_accounts_with_inventory INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN enable_multiple_godowns INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN enable_alternate_units INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN enable_separate_discount_col INTEGER NOT NULL DEFAULT 1;
ALTER TABLE company_profile ADD COLUMN block_negative_stock INTEGER NOT NULL DEFAULT 0;
ALTER TABLE company_profile ADD COLUMN gst_reg_type TEXT NOT NULL DEFAULT 'Regular';
ALTER TABLE company_profile ADD COLUMN gst_periodicity TEXT NOT NULL DEFAULT 'Monthly';
ALTER TABLE company_profile ADD COLUMN tds_tan TEXT;
ALTER TABLE company_profile ADD COLUMN tds_deductor_type TEXT NOT NULL DEFAULT 'Company';

-- 2. Ledger-level TDS Configuration
ALTER TABLE ledgers ADD COLUMN tds_deductible INTEGER NOT NULL DEFAULT 0;
ALTER TABLE ledgers ADD COLUMN tds_deductee_type TEXT NOT NULL DEFAULT 'Company';
ALTER TABLE ledgers ADD COLUMN default_tds_section_id INTEGER;

-- 3. Voucher Cost Centre Allocations (100% split per voucher entry line)
CREATE TABLE IF NOT EXISTS voucher_cost_centre_allocations (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id          INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    voucher_entry_id    INTEGER REFERENCES voucher_entries(id) ON DELETE CASCADE,
    ledger_id           INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    cost_centre_id      INTEGER NOT NULL REFERENCES cost_centres(id) ON DELETE RESTRICT,
    entry_type          TEXT    NOT NULL CHECK (entry_type IN ('DR', 'CR')),
    amount              TEXT    NOT NULL DEFAULT '0.0000'
);

CREATE INDEX IF NOT EXISTS idx_vcca_voucher ON voucher_cost_centre_allocations(voucher_id);
CREATE INDEX IF NOT EXISTS idx_vcca_cc ON voucher_cost_centre_allocations(cost_centre_id);

-- 4. Standard Indian TDS Sections
CREATE TABLE IF NOT EXISTS tds_sections (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    section_code        TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    description         TEXT    NOT NULL,
    rate_individual     TEXT    NOT NULL DEFAULT '0.0000',
    rate_other          TEXT    NOT NULL DEFAULT '0.0000',
    threshold_limit     TEXT    NOT NULL DEFAULT '0.0000',
    is_active           INTEGER NOT NULL DEFAULT 1
);

INSERT OR IGNORE INTO tds_sections (section_code, description, rate_individual, rate_other, threshold_limit) VALUES
('194C',   'Payment to Contractors',                '1.0000',  '2.0000',  '30000.0000'),
('194J',   'Professional & Technical Fees',         '10.0000', '10.0000', '30000.0000'),
('194H',   'Commission or Brokerage',               '5.0000',  '5.0000',  '15000.0000'),
('194I-L', 'Rent - Land, Building or Furniture',    '10.0000', '10.0000', '240000.0000'),
('194I-P', 'Rent - Plant & Machinery',              '2.0000',  '2.0000',  '240000.0000'),
('194A',   'Interest Other Than Securities',        '10.0000', '10.0000', '40000.0000');

-- 5. Voucher TDS Deduction Register
CREATE TABLE IF NOT EXISTS voucher_tds_entries (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id          INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    party_ledger_id     INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    tds_ledger_id       INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    tds_section_id      INTEGER NOT NULL REFERENCES tds_sections(id) ON DELETE RESTRICT,
    section_code        TEXT    NOT NULL,
    party_pan           TEXT,
    gross_amount        TEXT    NOT NULL DEFAULT '0.0000',
    applied_rate        TEXT    NOT NULL DEFAULT '0.0000',
    tds_amount          TEXT    NOT NULL DEFAULT '0.0000',
    pan_missing_206aa   INTEGER NOT NULL DEFAULT 0,
    challan_paid        INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_vte_voucher ON voucher_tds_entries(voucher_id);
CREATE INDEX IF NOT EXISTS idx_vte_section ON voucher_tds_entries(tds_section_id);

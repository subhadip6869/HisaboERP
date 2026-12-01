-- =============================================================================
-- HisaboERP V1 Initial Company Database Schema (SQLite)
-- Organization: OriginSD (https://originsd.vercel.app)
-- =============================================================================

PRAGMA foreign_keys = ON;

-- 1. Company Profile (Single active company metadata per .hisabo file)
CREATE TABLE IF NOT EXISTS company_profile (
    id                      INTEGER PRIMARY KEY CHECK (id = 1),
    company_code            TEXT    NOT NULL,
    name                    TEXT    NOT NULL,
    mailing_name            TEXT    NOT NULL,
    address                 TEXT,
    state_name              TEXT    NOT NULL DEFAULT 'West Bengal',
    state_code              TEXT    NOT NULL DEFAULT '19',
    pincode                 TEXT,
    phone                   TEXT,
    email                   TEXT,
    gstin                   TEXT,
    pan                     TEXT,
    financial_year_start    TEXT    NOT NULL, -- ISO-8601 YYYY-MM-DD (e.g. 2025-04-01)
    books_beginning_from    TEXT    NOT NULL, -- ISO-8601 YYYY-MM-DD
    base_currency_symbol    TEXT    NOT NULL DEFAULT '₹',
    base_currency_name      TEXT    NOT NULL DEFAULT 'INR',
    decimal_places          INTEGER NOT NULL DEFAULT 2,
    enable_inventory        INTEGER NOT NULL DEFAULT 1,
    enable_gst              INTEGER NOT NULL DEFAULT 1,
    enable_tds              INTEGER NOT NULL DEFAULT 0,
    enable_cost_centres     INTEGER NOT NULL DEFAULT 0,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now')),
    updated_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 2. Account Groups (28 Tally ERP 9 predefined groups + user-defined sub-groups)
CREATE TABLE IF NOT EXISTS account_groups (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_id               INTEGER REFERENCES account_groups(id) ON DELETE RESTRICT,
    nature                  TEXT    NOT NULL CHECK (nature IN ('ASSET', 'LIABILITY', 'INCOME', 'EXPENSE')),
    is_primary              INTEGER NOT NULL DEFAULT 0,
    affects_gross_profit    INTEGER NOT NULL DEFAULT 0,
    sort_order              INTEGER NOT NULL DEFAULT 100,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_account_groups_parent ON account_groups(parent_id);

-- 3. Cost Centres
CREATE TABLE IF NOT EXISTS cost_centres (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_id               INTEGER REFERENCES cost_centres(id) ON DELETE RESTRICT,
    category                TEXT    NOT NULL DEFAULT 'Primary Cost Category',
    is_active               INTEGER NOT NULL DEFAULT 1,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 4. Ledgers (All monetary amounts stored as TEXT with scale 4 for exact BigDecimal precision)
CREATE TABLE IF NOT EXISTS ledgers (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    alias                   TEXT,
    group_id                INTEGER NOT NULL REFERENCES account_groups(id) ON DELETE RESTRICT,
    opening_balance         TEXT    NOT NULL DEFAULT '0.0000',
    opening_balance_type    TEXT    NOT NULL DEFAULT 'DR' CHECK (opening_balance_type IN ('DR', 'CR')),
    current_balance         TEXT    NOT NULL DEFAULT '0.0000',
    current_balance_type    TEXT    NOT NULL DEFAULT 'DR' CHECK (current_balance_type IN ('DR', 'CR')),
    gstin                   TEXT,
    state_code              TEXT,
    pan                     TEXT,
    registration_type       TEXT    DEFAULT 'REGULAR',
    credit_limit            TEXT    DEFAULT '0.0000',
    credit_days             INTEGER DEFAULT 0,
    bank_account_no         TEXT,
    ifsc_code               TEXT,
    bank_name               TEXT,
    is_system_default       INTEGER NOT NULL DEFAULT 0,
    is_active               INTEGER NOT NULL DEFAULT 1,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now')),
    updated_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_ledgers_group ON ledgers(group_id);
CREATE INDEX IF NOT EXISTS idx_ledgers_name ON ledgers(name);

-- 5. Voucher Types (Contra, Payment, Receipt, Journal, Sales, Purchase, Credit Note, Debit Note, Stock Journal)
CREATE TABLE IF NOT EXISTS voucher_types (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_type             TEXT    NOT NULL CHECK (parent_type IN (
                                'CONTRA', 'PAYMENT', 'RECEIPT', 'JOURNAL',
                                'SALES', 'PURCHASE', 'CREDIT_NOTE', 'DEBIT_NOTE', 'STOCK_JOURNAL'
                            )),
    numbering_method        TEXT    NOT NULL DEFAULT 'AUTOMATIC' CHECK (numbering_method IN ('AUTOMATIC', 'MANUAL')),
    prefix                  TEXT    NOT NULL DEFAULT '',
    suffix                  TEXT    NOT NULL DEFAULT '',
    starting_number         INTEGER NOT NULL DEFAULT 1,
    next_number             INTEGER NOT NULL DEFAULT 1,
    is_system_default       INTEGER NOT NULL DEFAULT 0,
    is_active               INTEGER NOT NULL DEFAULT 1
);

-- 6. Units of Measure
CREATE TABLE IF NOT EXISTS units_of_measure (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    symbol                  TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    formal_name             TEXT    NOT NULL,
    uqc_code                TEXT,
    decimal_places          INTEGER NOT NULL DEFAULT 2,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 7. Stock Groups
CREATE TABLE IF NOT EXISTS stock_groups (
    id                          INTEGER PRIMARY KEY AUTOINCREMENT,
    name                        TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_id                   INTEGER REFERENCES stock_groups(id) ON DELETE RESTRICT,
    should_quantities_be_added  INTEGER NOT NULL DEFAULT 1,
    created_at                  TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 8. Stock Categories
CREATE TABLE IF NOT EXISTS stock_categories (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_id               INTEGER REFERENCES stock_categories(id) ON DELETE RESTRICT,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 9. Godowns (Warehouses / Locations)
CREATE TABLE IF NOT EXISTS godowns (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    parent_id               INTEGER REFERENCES godowns(id) ON DELETE RESTRICT,
    address                 TEXT,
    is_primary              INTEGER NOT NULL DEFAULT 0,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

-- 10. Stock Items (with HSN/SAC & GST rates)
CREATE TABLE IF NOT EXISTS stock_items (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    name                    TEXT    NOT NULL UNIQUE COLLATE NOCASE,
    alias                   TEXT,
    stock_group_id          INTEGER REFERENCES stock_groups(id) ON DELETE RESTRICT,
    stock_category_id       INTEGER REFERENCES stock_categories(id) ON DELETE RESTRICT,
    unit_id                 INTEGER NOT NULL REFERENCES units_of_measure(id) ON DELETE RESTRICT,
    hsn_sac_code            TEXT,
    gst_taxability          TEXT    NOT NULL DEFAULT 'TAXABLE' CHECK (gst_taxability IN ('TAXABLE', 'EXEMPT', 'NIL_RATED', 'NON_GST')),
    gst_rate                TEXT    NOT NULL DEFAULT '0.0000',
    cgst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    sgst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    igst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    cess_rate               TEXT    NOT NULL DEFAULT '0.0000',
    opening_qty             TEXT    NOT NULL DEFAULT '0.0000',
    opening_rate            TEXT    NOT NULL DEFAULT '0.0000',
    opening_value           TEXT    NOT NULL DEFAULT '0.0000',
    current_qty             TEXT    NOT NULL DEFAULT '0.0000',
    current_value           TEXT    NOT NULL DEFAULT '0.0000',
    costing_method          TEXT    NOT NULL DEFAULT 'AVG_COST',
    is_active               INTEGER NOT NULL DEFAULT 1,
    created_at              TEXT    NOT NULL DEFAULT (datetime('now')),
    updated_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_stock_items_group ON stock_items(stock_group_id);
CREATE INDEX IF NOT EXISTS idx_stock_items_hsn ON stock_items(hsn_sac_code);

-- 11. Vouchers Header
CREATE TABLE IF NOT EXISTS vouchers (
    id                          INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_number              TEXT    NOT NULL,
    voucher_type_id             INTEGER NOT NULL REFERENCES voucher_types(id) ON DELETE RESTRICT,
    voucher_type_code           TEXT    NOT NULL,
    voucher_date                TEXT    NOT NULL, -- ISO-8601 YYYY-MM-DD
    effective_date              TEXT    NOT NULL,
    reference_no                TEXT,
    reference_date              TEXT,
    party_ledger_id             INTEGER REFERENCES ledgers(id) ON DELETE RESTRICT,
    narration                   TEXT,
    total_amount                TEXT    NOT NULL DEFAULT '0.0000',
    status                      TEXT    NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED', 'CANCELLED', 'DRAFT', 'POST_DATED')),
    is_optional                 INTEGER NOT NULL DEFAULT 0,
    place_of_supply_state_code  TEXT,
    created_at                  TEXT    NOT NULL DEFAULT (datetime('now')),
    updated_at                  TEXT    NOT NULL DEFAULT (datetime('now')),
    cancelled_at                TEXT,
    UNIQUE(voucher_type_id, voucher_number)
);

CREATE INDEX IF NOT EXISTS idx_vouchers_date ON vouchers(voucher_date);
CREATE INDEX IF NOT EXISTS idx_vouchers_type ON vouchers(voucher_type_id);
CREATE INDEX IF NOT EXISTS idx_vouchers_status ON vouchers(status);

-- 12. Voucher Accounting Entries (Double-Entry Lines)
CREATE TABLE IF NOT EXISTS voucher_entries (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id              INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    line_no                 INTEGER NOT NULL,
    ledger_id               INTEGER NOT NULL REFERENCES ledgers(id) ON DELETE RESTRICT,
    entry_type              TEXT    NOT NULL CHECK (entry_type IN ('DR', 'CR')),
    amount                  TEXT    NOT NULL,
    cost_centre_id          INTEGER REFERENCES cost_centres(id) ON DELETE RESTRICT,
    narration               TEXT,
    instrument_no           TEXT,
    instrument_date         TEXT,
    bank_reconcile_date     TEXT
);

CREATE INDEX IF NOT EXISTS idx_voucher_entries_voucher ON voucher_entries(voucher_id);
CREATE INDEX IF NOT EXISTS idx_voucher_entries_ledger ON voucher_entries(ledger_id);

-- 13. Voucher Inventory Entries (Stock Movements)
CREATE TABLE IF NOT EXISTS voucher_inventory_entries (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    voucher_id              INTEGER NOT NULL REFERENCES vouchers(id) ON DELETE CASCADE,
    line_no                 INTEGER NOT NULL,
    stock_item_id           INTEGER NOT NULL REFERENCES stock_items(id) ON DELETE RESTRICT,
    godown_id               INTEGER REFERENCES godowns(id) ON DELETE RESTRICT,
    movement_type           TEXT    NOT NULL CHECK (movement_type IN ('IN', 'OUT')),
    quantity                TEXT    NOT NULL,
    rate                    TEXT    NOT NULL,
    discount_percent        TEXT    NOT NULL DEFAULT '0.0000',
    amount                  TEXT    NOT NULL,
    hsn_sac_code            TEXT,
    gst_rate                TEXT    NOT NULL DEFAULT '0.0000',
    cgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    sgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    igst_amount             TEXT    NOT NULL DEFAULT '0.0000'
);

CREATE INDEX IF NOT EXISTS idx_voucher_inv_voucher ON voucher_inventory_entries(voucher_id);
CREATE INDEX IF NOT EXISTS idx_voucher_inv_item ON voucher_inventory_entries(stock_item_id);

-- 14. GST Statutory Details
CREATE TABLE IF NOT EXISTS gst_details (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    entity_type             TEXT    NOT NULL CHECK (entity_type IN ('COMPANY', 'LEDGER', 'STOCK_ITEM', 'VOUCHER')),
    entity_id               INTEGER NOT NULL,
    gstin                   TEXT,
    state_code              TEXT,
    registration_type       TEXT,
    hsn_sac_code            TEXT,
    supply_type             TEXT    CHECK (supply_type IN ('INTRA_STATE', 'INTER_STATE')),
    taxable_value           TEXT    NOT NULL DEFAULT '0.0000',
    cgst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    cgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    sgst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    sgst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    igst_rate               TEXT    NOT NULL DEFAULT '0.0000',
    igst_amount             TEXT    NOT NULL DEFAULT '0.0000',
    cess_amount             TEXT    NOT NULL DEFAULT '0.0000',
    reverse_charge          INTEGER NOT NULL DEFAULT 0,
    invoice_type            TEXT    DEFAULT 'B2B',
    created_at              TEXT    NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_gst_details_entity ON gst_details(entity_type, entity_id);

-- 15. Immutable Audit Log
CREATE TABLE IF NOT EXISTS audit_logs (
    id                      INTEGER PRIMARY KEY AUTOINCREMENT,
    entity_type             TEXT    NOT NULL,
    entity_id               INTEGER NOT NULL,
    action                  TEXT    NOT NULL CHECK (action IN ('CREATE', 'UPDATE', 'CANCEL', 'DELETE', 'RESTORE')),
    before_snapshot         TEXT,
    after_snapshot          TEXT,
    performed_by            TEXT    NOT NULL DEFAULT 'LOCAL_USER',
    performed_at            TEXT    NOT NULL DEFAULT (datetime('now')),
    details                 TEXT
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_time ON audit_logs(performed_at);

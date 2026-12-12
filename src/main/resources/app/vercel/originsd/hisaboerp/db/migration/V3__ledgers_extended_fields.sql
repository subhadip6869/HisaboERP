-- =============================================================================
-- HisaboERP V3 Schema Migration: Extended Ledger Details & Account Group System Flags
-- Organization: OriginSD (https://originsd.vercel.app)
-- =============================================================================

-- 1. Extend Ledgers with Party Contact, Bank Branch, and Tax/HSN Metadata
ALTER TABLE ledgers ADD COLUMN state_name TEXT;
ALTER TABLE ledgers ADD COLUMN address TEXT;
ALTER TABLE ledgers ADD COLUMN phone TEXT;
ALTER TABLE ledgers ADD COLUMN email TEXT;
ALTER TABLE ledgers ADD COLUMN bank_account_holder TEXT;
ALTER TABLE ledgers ADD COLUMN bank_branch TEXT;
ALTER TABLE ledgers ADD COLUMN tax_type TEXT;
ALTER TABLE ledgers ADD COLUMN tax_head TEXT;
ALTER TABLE ledgers ADD COLUMN tax_rate TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE ledgers ADD COLUMN gst_applicable INTEGER NOT NULL DEFAULT 0;
ALTER TABLE ledgers ADD COLUMN hsn_sac TEXT;

-- 2. Protect the 28 pre-seeded primary and sub-groups with explicit system flag
ALTER TABLE account_groups ADD COLUMN is_system_default INTEGER NOT NULL DEFAULT 0;

UPDATE account_groups
SET is_system_default = 1
WHERE is_primary = 1
   OR sort_order BETWEEN 1 AND 28
   OR name IN (
       'Reserves & Surplus', 'Bank OD A/c', 'Secured Loans', 'Unsecured Loans',
       'Duties & Taxes', 'Provisions', 'Sundry Creditors', 'Stock-in-Hand',
       'Deposits (Asset)', 'Loans & Advances (Asset)', 'Sundry Debtors',
       'Cash-in-Hand', 'Bank Accounts'
   );

-- =============================================================================
-- HisaboERP V5 Schema Migration: Complete Inventory, Indian GST Units,
-- Alternate Unit Conversions, Godowns, and Service Items
-- Organization: OriginSD (https://originsd.vercel.app)
-- =============================================================================

-- 1. Extend Stock Groups with optional Group-level HSN/GST defaults & system flag
ALTER TABLE stock_groups ADD COLUMN default_hsn_sac TEXT;
ALTER TABLE stock_groups ADD COLUMN default_gst_rate TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE stock_groups ADD COLUMN is_system_default INTEGER NOT NULL DEFAULT 0;

INSERT OR IGNORE INTO stock_groups (name, parent_id, should_quantities_be_added, is_system_default)
VALUES ('Primary', NULL, 1, 1);

UPDATE stock_groups SET is_system_default = 1 WHERE name = 'Primary' COLLATE NOCASE;

-- 2. Seed all 22 official Indian GST-compliant commercial Units of Measure idempotently
INSERT OR IGNORE INTO units_of_measure (symbol, formal_name, uqc_code, decimal_places) VALUES
    ('Nos',  'Numbers',        'NOS', 0),
    ('Pcs',  'Pieces',         'PCS', 0),
    ('Box',  'Boxes',          'BOX', 0),
    ('Pkt',  'Packets',        'PAC', 0),
    ('Ctn',  'Cartons',        'CTN', 0),
    ('Doz',  'Dozens',         'DOZ', 0),
    ('Set',  'Sets',           'SET', 0),
    ('Prs',  'Pairs',          'PRS', 0),
    ('Kg',   'Kilograms',      'KGS', 3),
    ('Gm',   'Grams',          'GMS', 2),
    ('Qtl',  'Quintals',       'QTL', 3),
    ('MT',   'Metric Tons',    'MTS', 3),
    ('Ltr',  'Litres',         'LTR', 3),
    ('Ml',   'Millilitres',    'MLT', 2),
    ('Mtr',  'Meters',         'MTR', 2),
    ('Cm',   'Centimeters',    'CMS', 2),
    ('Sqft', 'Square Feet',    'SQF', 2),
    ('Sqmt', 'Square Meters',  'SQM', 2),
    ('Roll', 'Rolls',          'ROL', 0),
    ('Btl',  'Bottles',        'BTL', 0),
    ('Bag',  'Bags',           'BAG', 0),
    ('Hrs',  'Hours',          'OTH', 2);

-- Standardize UQC codes to official GST 3-letter codes on pre-V5 rows
UPDATE units_of_measure SET uqc_code = 'NOS' WHERE symbol = 'Nos' COLLATE NOCASE;
UPDATE units_of_measure SET uqc_code = 'PCS' WHERE symbol = 'Pcs' COLLATE NOCASE;
UPDATE units_of_measure SET uqc_code = 'KGS' WHERE symbol = 'Kg'  COLLATE NOCASE;
UPDATE units_of_measure SET uqc_code = 'BOX' WHERE symbol = 'Box' COLLATE NOCASE;

-- 3. Ensure default 'Main Location' Godown exists
INSERT OR IGNORE INTO godowns (name, is_primary) VALUES ('Main Location', 1);

-- 4. Extend Stock Items with Goods/Service, SKU, Alternate Unit conversion, Pricing, Reorder & Default Godown
ALTER TABLE stock_items ADD COLUMN item_type TEXT NOT NULL DEFAULT 'GOODS';
ALTER TABLE stock_items ADD COLUMN sku_barcode TEXT;
ALTER TABLE stock_items ADD COLUMN alternate_unit_id INTEGER REFERENCES units_of_measure(id) ON DELETE RESTRICT;
ALTER TABLE stock_items ADD COLUMN alt_unit_qty TEXT NOT NULL DEFAULT '1.0000';
ALTER TABLE stock_items ADD COLUMN base_unit_qty TEXT NOT NULL DEFAULT '1.0000';
ALTER TABLE stock_items ADD COLUMN std_purchase_rate TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE stock_items ADD COLUMN std_selling_rate TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE stock_items ADD COLUMN reorder_level TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE stock_items ADD COLUMN default_godown_id INTEGER REFERENCES godowns(id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_stock_items_sku ON stock_items(sku_barcode);

-- 5. Extend Voucher Item Lines for Primary / Alternate Unit billing
ALTER TABLE voucher_item_lines ADD COLUMN billed_unit_id INTEGER REFERENCES units_of_measure(id) ON DELETE RESTRICT;
ALTER TABLE voucher_item_lines ADD COLUMN billed_qty TEXT NOT NULL DEFAULT '0.0000';
ALTER TABLE voucher_item_lines ADD COLUMN base_qty TEXT NOT NULL DEFAULT '0.0000';

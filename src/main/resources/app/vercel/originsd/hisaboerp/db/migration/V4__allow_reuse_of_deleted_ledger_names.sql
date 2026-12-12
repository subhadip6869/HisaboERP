-- =============================================================================
-- HisaboERP V4 Schema Migration: Free up names of previously soft-deleted ledgers
-- Organization: OriginSD (https://originsd.vercel.app)
-- =============================================================================

UPDATE ledgers
SET name = name || ' [deleted#' || id || ']'
WHERE is_active = 0
  AND is_system_default = 0
  AND name NOT LIKE '% [deleted#%';

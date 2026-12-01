package app.vercel.originsd.hisaboerp.features.inventory.domain;

/**
 * Pure domain entity for Godowns / Warehouses.
 */
public record Godown(long id, String name, Long parentId, String address, boolean primary) {
}

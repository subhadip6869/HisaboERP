package app.vercel.originsd.hisaboerp.features.inventory.domain;

/**
 * Pure domain entity for Stock Groups.
 */
public record StockGroup(long id, String name, Long parentId, boolean shouldQuantitiesBeAdded) {
}

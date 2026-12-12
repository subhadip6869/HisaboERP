package app.vercel.originsd.hisaboerp.features.inventory.domain;

/**
 * Distinguishes physical stock-tracked Goods from non-inventory Services (SAC).
 */
public enum ItemType {
    GOODS("Goods (Track Stock)"),
    SERVICE("Service (Non-Inventory, SAC)");

    private final String displayName;

    ItemType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static ItemType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return GOODS;
        }
        for (ItemType type : values()) {
            if (type.name().equalsIgnoreCase(raw.trim())) {
                return type;
            }
        }
        return GOODS;
    }
}

package app.vercel.originsd.hisaboerp.features.statutory.domain;

/**
 * GST registration categories for ledgers and companies.
 */
public enum GstRegistrationType {
    REGULAR("Regular"),
    COMPOSITION("Composition"),
    UNREGISTERED("Unregistered"),
    CONSUMER("Consumer"),
    SEZ("SEZ");

    private final String label;

    GstRegistrationType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static GstRegistrationType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return REGULAR;
        }
        for (GstRegistrationType t : values()) {
            if (t.name().equalsIgnoreCase(raw.trim()) || t.label.equalsIgnoreCase(raw.trim())) {
                return t;
            }
        }
        return REGULAR;
    }
}

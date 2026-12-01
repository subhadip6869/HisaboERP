package app.vercel.originsd.hisaboerp.core.theme;

/**
 * Built-in original visual themes for HisaboERP by OriginSD.
 */
public enum Theme {
    HISABO_LIGHT(
            "hisabo-light",
            "Origin Light",
            "/app/vercel/originsd/hisaboerp/styles/hisabo-light.css"
    ),
    HISABO_DARK(
            "hisabo-dark",
            "Origin Midnight",
            "/app/vercel/originsd/hisaboerp/styles/hisabo-dark.css"
    );

    private final String id;
    private final String displayName;
    private final String stylesheetResource;

    Theme(String id, String displayName, String stylesheetResource) {
        this.id = id;
        this.displayName = displayName;
        this.stylesheetResource = stylesheetResource;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getStylesheetResource() {
        return stylesheetResource;
    }

    public static Theme fromId(String id) {
        if (id == null) {
            return HISABO_LIGHT;
        }
        for (Theme theme : values()) {
            if (theme.id.equalsIgnoreCase(id.trim())) {
                return theme;
            }
        }
        return HISABO_LIGHT;
    }

    public Theme next() {
        return this == HISABO_LIGHT ? HISABO_DARK : HISABO_LIGHT;
    }
}

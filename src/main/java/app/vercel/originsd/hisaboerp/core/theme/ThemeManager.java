package app.vercel.originsd.hisaboerp.core.theme;

import app.vercel.originsd.hisaboerp.app.AppConfigService;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Scene;
import org.kordamp.bootstrapfx.BootstrapFX;

import java.net.URL;
import java.util.Objects;

/**
 * Manages runtime theme switching between tally-classic.css and enterprise-dark.css
 * layered over BootstrapFX.
 */
public final class ThemeManager {

    private final AppConfigService configService;
    private final ObjectProperty<Theme> currentTheme = new SimpleObjectProperty<>(Theme.HISABO_LIGHT);
    private Scene activeScene;

    public ThemeManager(AppConfigService configService) {
        this.configService = Objects.requireNonNull(configService, "configService must not be null");
        this.currentTheme.set(Theme.fromId(configService.getTheme()));
    }

    public void attachScene(Scene scene) {
        this.activeScene = Objects.requireNonNull(scene, "scene must not be null");
        applyTheme(currentTheme.get());
    }

    public void applyTheme(Theme theme) {
        Objects.requireNonNull(theme, "theme must not be null");
        currentTheme.set(theme);
        configService.setTheme(theme.getId());

        if (activeScene != null) {
            applyThemeToScene(activeScene);
        }
    }

    public void applyThemeToScene(Scene scene) {
        if (scene == null) {
            return;
        }
        Theme theme = currentTheme.get();
        scene.getStylesheets().clear();
        scene.getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        URL cssUrl = ThemeManager.class.getResource(theme.getStylesheetResource());
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        if (scene.getRoot() != null) {
            scene.getRoot().applyCss();
        }
    }

    public Theme toggleTheme() {
        Theme next = currentTheme.get().next();
        applyTheme(next);
        return next;
    }

    public Theme getCurrentTheme() {
        return currentTheme.get();
    }

    public ObjectProperty<Theme> currentThemeProperty() {
        return currentTheme;
    }
}

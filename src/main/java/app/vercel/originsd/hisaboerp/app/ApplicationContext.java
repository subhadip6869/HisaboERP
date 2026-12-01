package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.core.events.EventBus;
import app.vercel.originsd.hisaboerp.core.keyboard.FocusStack;
import app.vercel.originsd.hisaboerp.core.keyboard.ShortcutRegistry;
import app.vercel.originsd.hisaboerp.core.keyboard.SingleKeyHotkeyHandler;
import app.vercel.originsd.hisaboerp.core.keyboard.TallyKeymapEngine;
import app.vercel.originsd.hisaboerp.core.theme.ThemeManager;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Lightweight manual Constructor-Injection container for HisaboERP.
 * Keeps startup under 2 seconds with zero reflection or framework overhead.
 */
public final class ApplicationContext {

    private final AppPaths appPaths;
    private final AppConfigService configService;
    private final EventBus eventBus;
    private final ThemeManager themeManager;
    private final FocusStack focusStack;
    private final ShortcutRegistry shortcutRegistry;
    private final SingleKeyHotkeyHandler singleKeyHandler;
    private final TallyKeymapEngine keymapEngine;

    private ApplicationContext(
            AppPaths appPaths,
            AppConfigService configService,
            EventBus eventBus,
            ThemeManager themeManager,
            FocusStack focusStack,
            ShortcutRegistry shortcutRegistry,
            SingleKeyHotkeyHandler singleKeyHandler,
            TallyKeymapEngine keymapEngine
    ) {
        this.appPaths = Objects.requireNonNull(appPaths, "appPaths");
        this.configService = Objects.requireNonNull(configService, "configService");
        this.eventBus = Objects.requireNonNull(eventBus, "eventBus");
        this.themeManager = Objects.requireNonNull(themeManager, "themeManager");
        this.focusStack = Objects.requireNonNull(focusStack, "focusStack");
        this.shortcutRegistry = Objects.requireNonNull(shortcutRegistry, "shortcutRegistry");
        this.singleKeyHandler = Objects.requireNonNull(singleKeyHandler, "singleKeyHandler");
        this.keymapEngine = Objects.requireNonNull(keymapEngine, "keymapEngine");
    }

    /**
     * Bootstraps core services using OS-standard user-specific directories.
     */
    public static ApplicationContext bootstrap() {
        AppPaths paths = AppPaths.resolveDefault();
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);
        EventBus bus = new EventBus();
        ThemeManager themeManager = new ThemeManager(config);
        FocusStack focusStack = new FocusStack();
        ShortcutRegistry shortcutRegistry = new ShortcutRegistry();
        SingleKeyHotkeyHandler singleKeyHandler = new SingleKeyHotkeyHandler();
        TallyKeymapEngine keymapEngine = new TallyKeymapEngine(shortcutRegistry, singleKeyHandler, focusStack);

        return new ApplicationContext(
                paths,
                config,
                bus,
                themeManager,
                focusStack,
                shortcutRegistry,
                singleKeyHandler,
                keymapEngine
        );
    }

    public AppPaths getAppPaths() {
        return appPaths;
    }

    public AppConfigService getConfigService() {
        return configService;
    }

    public EventBus getEventBus() {
        return eventBus;
    }

    public ThemeManager getThemeManager() {
        return themeManager;
    }

    public FocusStack getFocusStack() {
        return focusStack;
    }

    public ShortcutRegistry getShortcutRegistry() {
        return shortcutRegistry;
    }

    public SingleKeyHotkeyHandler getSingleKeyHandler() {
        return singleKeyHandler;
    }

    public TallyKeymapEngine getKeymapEngine() {
        return keymapEngine;
    }

    public Path getDefaultDataDirectory() {
        return configService.getCompanyDataDirectory();
    }

    /**
     * Releases any open resources cleanly on application exit.
     */
    public void shutdown() {
        // Active company ConnectionManager and background executors will be closed here.
    }
}

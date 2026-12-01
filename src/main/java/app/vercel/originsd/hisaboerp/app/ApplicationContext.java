package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.core.events.EventBus;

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

    private ApplicationContext(AppPaths appPaths, AppConfigService configService, EventBus eventBus) {
        this.appPaths = Objects.requireNonNull(appPaths, "appPaths");
        this.configService = Objects.requireNonNull(configService, "configService");
        this.eventBus = Objects.requireNonNull(eventBus, "eventBus");
    }

    /**
     * Bootstraps core services using OS-standard user-specific directories.
     */
    public static ApplicationContext bootstrap() {
        AppPaths paths = AppPaths.resolveDefault();
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);
        EventBus bus = new EventBus();
        return new ApplicationContext(paths, config, bus);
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

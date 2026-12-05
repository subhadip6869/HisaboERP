package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.features.gateway.presentation.MainShellController;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Logger;

/**
 * Primary JavaFX Application lifecycle entry point for HisaboERP.
 */
public class HisaboApplication extends Application {

    private static final Logger LOGGER = Logger.getLogger(HisaboApplication.class.getName());
    public static final String APP_NAME = "HisaboERP";
    public static final String APP_VERSION = resolveAppVersion();
    public static final String GITHUB_REPO = "subhadip6869/HisaboERP";
    public static final String VENDOR = "OriginSD";
    private static final String MAIN_SHELL_FXML = "/app/vercel/originsd/hisaboerp/features/gateway/MainShell.fxml";
    private static final String APP_ICON_PATH = "/app/vercel/originsd/hisaboerp/assets/icons/hisaboerp.png";
    private static final String METADATA_PATH = "/app/vercel/originsd/hisaboerp/app-metadata.properties";

    private ApplicationContext context;

    @Override
    public void init() {
        Locale.setDefault(Locale.forLanguageTag("en-IN"));
        Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
        this.context = ApplicationContext.bootstrap();
        LOGGER.info("HisaboERP ApplicationContext bootstrapped.");
    }

    @Override
    public void start(Stage primaryStage) throws IOException {
        Platform.setImplicitExit(true);

        URL fxmlUrl = HisaboApplication.class.getResource(MAIN_SHELL_FXML);
        if (fxmlUrl == null) {
            throw new IllegalStateException("Missing FXML resource: " + MAIN_SHELL_FXML);
        }

        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();

        MainShellController controller = loader.getController();
        controller.initializeContext(context);

        Scene scene = new Scene(root, 1280, 800);
        context.getThemeManager().attachScene(scene);
        context.getKeymapEngine().install(scene);

        primaryStage.setTitle(APP_NAME + " - " + VENDOR);
        primaryStage.setMinWidth(1024);
        primaryStage.setMinHeight(680);
        loadAppIcon().ifPresent(primaryStage.getIcons()::add);
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    public static Optional<Image> loadAppIcon() {
        try (InputStream stream = HisaboApplication.class.getResourceAsStream(APP_ICON_PATH)) {
            if (stream != null) {
                return Optional.of(new Image(stream));
            }
        } catch (IOException ignored) {
            // Optional icon resource
        }
        return Optional.empty();
    }

    public static String getAppVersion() {
        return APP_VERSION;
    }

    private static String resolveAppVersion() {
        String sysProp = System.getProperty("hisaboerp.version");
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        try (InputStream stream = HisaboApplication.class.getResourceAsStream(METADATA_PATH)) {
            if (stream != null) {
                Properties props = new Properties();
                props.load(stream);
                String propVersion = props.getProperty("app.version");
                if (propVersion != null && !propVersion.isBlank() && !propVersion.contains("${")) {
                    return propVersion.trim();
                }
            }
        } catch (IOException ignored) {
            // Fall back to manifest/default version
        }
        String implVersion = HisaboApplication.class.getPackage() != null
                ? HisaboApplication.class.getPackage().getImplementationVersion()
                : null;
        if (implVersion != null && !implVersion.isBlank()) {
            return implVersion.trim();
        }
        return "1.0.1";
    }

    @Override
    public void stop() {
        if (context != null) {
            context.shutdown();
        }
        LOGGER.info("HisaboERP shutdown complete.");
    }
}

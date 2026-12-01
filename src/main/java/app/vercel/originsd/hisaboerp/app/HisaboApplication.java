package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.features.gateway.presentation.MainShellController;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Primary JavaFX Application lifecycle entry point for HisaboERP.
 */
public class HisaboApplication extends Application {

    private static final Logger LOGGER = Logger.getLogger(HisaboApplication.class.getName());
    public static final String APP_NAME = "HisaboERP";
    public static final String APP_VERSION = "1.0.0";
    public static final String VENDOR = "OriginSD";
    private static final String MAIN_SHELL_FXML = "/app/vercel/originsd/hisaboerp/features/gateway/MainShell.fxml";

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
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    @Override
    public void stop() {
        if (context != null) {
            context.shutdown();
        }
        LOGGER.info("HisaboERP shutdown complete.");
    }
}

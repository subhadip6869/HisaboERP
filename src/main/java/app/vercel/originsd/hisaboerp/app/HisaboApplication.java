package app.vercel.originsd.hisaboerp.app;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.kordamp.bootstrapfx.BootstrapFX;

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

    private ApplicationContext context;

    @Override
    public void init() {
        Locale.setDefault(Locale.forLanguageTag("en-IN"));
        Thread.setDefaultUncaughtExceptionHandler(new GlobalExceptionHandler());
        this.context = ApplicationContext.bootstrap();
        LOGGER.info("HisaboERP ApplicationContext bootstrapped.");
    }

    @Override
    public void start(Stage primaryStage) {
        Platform.setImplicitExit(true);

        StackPane root = new StackPane(new Label(APP_NAME + " v" + APP_VERSION + " - " + VENDOR));
        Scene scene = new Scene(root, 1280, 800);
        scene.getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());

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

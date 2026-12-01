package app.vercel.originsd.hisaboerp;

import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import javafx.application.Application;

/**
 * Classpath-safe application entry point for HisaboERP.
 * Launches JavaFX without requiring a modular runtime on the application classpath.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(HisaboApplication.class, args);
    }
}

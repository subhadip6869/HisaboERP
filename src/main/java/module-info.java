module app.vercel.originsd.hisaboerp {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.web;

    requires org.controlsfx.controls;
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.bootstrapfx.core;
    requires eu.hansolo.tilesfx;

    opens app.vercel.originsd.hisaboerp to javafx.fxml;
    exports app.vercel.originsd.hisaboerp;
}
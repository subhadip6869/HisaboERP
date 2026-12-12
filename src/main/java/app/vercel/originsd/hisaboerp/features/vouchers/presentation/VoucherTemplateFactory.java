package app.vercel.originsd.hisaboerp.features.vouchers.presentation;

import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherTemplateMode;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import java.io.IOException;
import java.net.URL;
import java.util.Objects;

/**
 * Open/Closed factory loading specialized voucher body FXML templates and their
 * {@link VoucherFormController} implementations for the active {@link VoucherTemplateMode}.
 */
public final class VoucherTemplateFactory {

    public record LoadedTemplate(Node root, VoucherFormController controller) {
    }

    public LoadedTemplate load(VoucherTemplateMode mode) {
        Objects.requireNonNull(mode, "mode must not be null");
        String path = mode.getFxmlResourcePath();
        URL resource = getClass().getResource(path);
        if (resource == null) {
            throw new IllegalStateException("Voucher template FXML not found: " + path);
        }
        try {
            FXMLLoader loader = new FXMLLoader(resource);
            Node root = loader.load();
            Object controller = loader.getController();
            if (!(controller instanceof VoucherFormController formController)) {
                throw new IllegalStateException(
                        "Controller for " + path + " must implement VoucherFormController");
            }
            return new LoadedTemplate(root, formController);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load voucher template: " + path, e);
        }
    }
}

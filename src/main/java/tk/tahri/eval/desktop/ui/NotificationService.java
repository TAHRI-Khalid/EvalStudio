package tk.tahri.eval.desktop.ui;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

import java.net.URL;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class NotificationService {

    public enum ToastType { INFO, SUCCESS, WARNING, ERROR }

    public interface ToastPresenter {
        void showToast(String title, String message, ToastType type);
    }

    private ToastPresenter toastPresenter;

    public void setToastPresenter(ToastPresenter presenter) {
        this.toastPresenter = presenter;
    }

    public void showToast(String title, String message, ToastType type) {
        if (toastPresenter != null) {
            Platform.runLater(() -> toastPresenter.showToast(title, message, type));
        } else {
            switch (type) {
                case SUCCESS -> showInfoDialog(Objects.requireNonNullElse(title, "Succès"), message);
                case ERROR -> showErrorDialog(Objects.requireNonNullElse(title, "Erreur"), null, message);
                case WARNING -> showWarningDialog(Objects.requireNonNullElse(title, "Attention"), message);
                case INFO -> showInfoDialog(Objects.requireNonNullElse(title, "Information"), message);
            }
        }
    }

    // --- SUCCESS ---
    public void showSuccess(String title, String message) {
        showToast(title, message, ToastType.SUCCESS);
    }

    // --- INFO ---
    public void showInfo(String title, String message) {
        showToast(title, message, ToastType.INFO);
    }

    // --- WARNING ---
    public void showWarning(String title, String message) {
        showToast(title, message, ToastType.WARNING);
    }

    // --- ERROR ---
    public void showError(String title, String message) {
        showToast(title, message, ToastType.ERROR);
    }

    // --- MODAL DIALOGS (Fallbacks ou alertes explicites) ---
    public void showInfoDialog(String title, String message) {
        Platform.runLater(() -> {
            Alert alert = createAlert(Alert.AlertType.INFORMATION, title, null, message);
            alert.showAndWait();
        });
    }

    public void showWarningDialog(String title, String message) {
        Platform.runLater(() -> {
            Alert alert = createAlert(Alert.AlertType.WARNING, title, null, message);
            alert.showAndWait();
        });
    }

    public void showErrorDialog(String title, String header, String message) {
        Platform.runLater(() -> {
            Alert alert = createAlert(Alert.AlertType.ERROR, title, Objects.requireNonNullElse(header, "Une erreur est survenue"), message);
            alert.showAndWait();
        });
    }

    private Alert createAlert(Alert.AlertType type, String title, String header, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(Objects.requireNonNullElse(title, "Notification"));
        alert.setHeaderText(header);
        alert.setContentText(message);
        try {
            URL cssUrl = getClass().getResource("/css/style.css");
            if (cssUrl != null) {
                alert.getDialogPane().getStylesheets().add(cssUrl.toExternalForm());
            }
        } catch (Exception _) {
            // Feuille de style optionnelle
        }
        Window owner = Window.getWindows().stream()
                .filter(Window::isShowing)
                .findFirst()
                .orElse(null);
        if (owner != null) {
            alert.initOwner(owner);
        }
        return alert;
    }

    public boolean confirm(String title, String header, String message) {
        return confirm(title, header, message, "Confirmer", "Annuler");
    }

    public boolean confirm(String title, String header, String message, String confirmText, String cancelText) {
        if (Platform.isFxApplicationThread()) {
            return showConfirmDialog(title, header, message, confirmText, cancelText);
        }
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        Platform.runLater(() -> future.complete(showConfirmDialog(title, header, message, confirmText, cancelText)));
        try {
            return future.get();
        } catch (Exception _) {
            return false;
        }
    }

    private boolean showConfirmDialog(String title, String header, String message, String confirmText, String cancelText) {
        try {
            Alert alert = createAlert(Alert.AlertType.CONFIRMATION, title, header, message);

            ButtonType btnConfirm = new ButtonType(
                    Objects.requireNonNullElse(confirmText, "Confirmer"), ButtonBar.ButtonData.OK_DONE);
            ButtonType btnCancel = new ButtonType(
                    Objects.requireNonNullElse(cancelText, "Annuler"), ButtonBar.ButtonData.CANCEL_CLOSE);
            alert.getDialogPane().getButtonTypes().setAll(btnConfirm, btnCancel);

            // Bouton rouge pour les actions de suppression ou destructives
            boolean isDestructive = isDestructiveAction(title, header, message, confirmText);
            Node confirmBtn = alert.getDialogPane().lookupButton(btnConfirm);
            if (confirmBtn != null && isDestructive) {
                confirmBtn.getStyleClass().add("btn-danger");
                String baseStyle = "-fx-background-color: #ba1a1a; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 6px; -fx-cursor: hand; -fx-padding: 8 16;";
                String hoverStyle = "-fx-background-color: #931212; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 6px; -fx-cursor: hand; -fx-padding: 8 16;";
                confirmBtn.setStyle(baseStyle);
                confirmBtn.setOnMouseEntered(_ -> confirmBtn.setStyle(hoverStyle));
                confirmBtn.setOnMouseExited(_ -> confirmBtn.setStyle(baseStyle));
            }

            Node cancelBtn = alert.getDialogPane().lookupButton(btnCancel);
            if (cancelBtn != null) {
                cancelBtn.setStyle("-fx-background-radius: 6px; -fx-padding: 8 16; -fx-cursor: hand;");
            }

            Optional<ButtonType> result = alert.showAndWait();
            return result.isPresent() && (result.get() == btnConfirm || result.get() == ButtonType.OK);
        } catch (Exception _) {
            return false;
        }
    }

    private boolean isDestructiveAction(String title, String header, String message, String confirmText) {
        String combined = (Objects.requireNonNullElse(title, "") + " "
                + Objects.requireNonNullElse(header, "") + " "
                + Objects.requireNonNullElse(message, "") + " "
                + Objects.requireNonNullElse(confirmText, "")).toLowerCase(Locale.ROOT);

        return combined.contains("supprim")
                || combined.contains("retir")
                || combined.contains("effac")
                || combined.contains("reinitialis")
                || combined.contains("réinitialis")
                || combined.contains("reset")
                || combined.contains("delete")
                || combined.contains("remove");
    }
}

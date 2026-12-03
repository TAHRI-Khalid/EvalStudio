package tk.tahri.eval.desktop;

import atlantafx.base.theme.PrimerLight;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppContext;
import tk.tahri.eval.desktop.config.AppPaths;

import java.util.Objects;

public class EvalDesktopApplication extends Application {

    private static final Logger log = LoggerFactory.getLogger(EvalDesktopApplication.class);

    private AppContext appContext;

    @Override
    public void init() {
        AppPaths.init();
    }

    @Override
    public void start(Stage primaryStage) {
        long startNanos = System.nanoTime();
        try {
            // Applique le thème immédiatement
            Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());

            // Initialisation directe du contexte léger (H2 JDBC + services + contrôleurs)
            this.appContext = AppContext.createDefault();

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/main-layout.fxml"));
            loader.setControllerFactory(appContext::getBean);
            Parent root = loader.load();

            Scene scene = new Scene(root, 1240, 800);
            try (var iconStream = getClass().getResourceAsStream("/icons/app-icon.png")) {
                if (iconStream != null) {
                    primaryStage.getIcons().add(new Image(iconStream));
                }
            } catch (Exception _) {
                // Icône optionnelle
            }

            primaryStage.setTitle("EVAL - Studio d'Évaluation & Correction Automatique (Desktop)");
            primaryStage.setMinWidth(1050);
            primaryStage.setMinHeight(680);
            primaryStage.setScene(scene);
            primaryStage.show();

            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("EvalStudio démarré en {} ms", elapsedMs);

            // Précharge le modèle ONNX en arrière-plan après l'affichage de la fenêtre
            appContext.prewarmVisionAsync();
        } catch (Exception ex) {
            handleStartupFailure(ex);
        }
    }

    private void handleStartupFailure(Throwable ex) {
        log.error("Erreur critique au démarrage d'EvalStudio", ex);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Erreur de démarrage");
        alert.setHeaderText("Impossible de démarrer l'application");
        String message = ex != null
                ? Objects.requireNonNullElse(ex.getMessage(), "Une erreur inconnue est survenue au démarrage.")
                : "Une erreur inconnue est survenue au démarrage.";
        alert.setContentText(message);
        alert.showAndWait();
        Platform.exit();
    }

    @Override
    public void stop() {
        if (appContext != null) {
            appContext.close();
        }
    }

    public static void main(String[] args) {
        Application.launch(EvalDesktopApplication.class, args);
    }
}

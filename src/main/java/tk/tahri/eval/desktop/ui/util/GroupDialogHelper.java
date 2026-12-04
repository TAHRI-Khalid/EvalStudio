package tk.tahri.eval.desktop.ui.util;

import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Window;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.service.GroupService;
import tk.tahri.eval.desktop.service.ImageStorageService;
import tk.tahri.eval.desktop.ui.NotificationService;

import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Boîtes de dialogue réutilisables pour la création, l'édition et la suppression des groupes.
 */
public final class GroupDialogHelper {

    private static final Logger log = LoggerFactory.getLogger(GroupDialogHelper.class);

    public static final String[] THEME_COLORS = {
            "#216cd3", "#1f8e3f", "#e52592", "#e8710a", "#38adbc", "#9334e6", "#4285f4", "#5f6368"
    };
    public static final String DEFAULT_THEME = "#216cd3";

    private GroupDialogHelper() {
    }

    public static File resolveLogoFile(String logoUrl, ImageStorageService imageStorageService) {
        if (logoUrl == null || logoUrl.isBlank() || imageStorageService == null) return null;
        try {
            Path sm = imageStorageService.getImagePath(logoUrl, ImageStorageService.ImageFolder.GROUP_LOGOS, false);
            if (sm != null && Files.exists(sm)) return sm.toFile();
            Path xm = imageStorageService.getImagePath(logoUrl, ImageStorageService.ImageFolder.GROUP_LOGOS, true);
            if (xm != null && Files.exists(xm)) return xm.toFile();
            File direct = new File(logoUrl);
            if (direct.exists()) return direct;
        } catch (Exception ex) {
            log.warn("Impossible de résoudre le fichier logo : {}", logoUrl, ex);
        }
        return null;
    }

    public static Optional<Group> showGroupDialog(Group existing,
                                                  Window owner,
                                                  GroupService groupService,
                                                  ImageStorageService imageStorageService,
                                                  NotificationService notificationService) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(existing == null ? "Nouveau groupe" : "Modifier le groupe");
        dialog.setHeaderText(existing == null ? "Créez un groupe pour vos étudiants" : "Mettez à jour les informations du groupe");
        dialog.setResizable(true);

        if (owner != null) {
            dialog.initOwner(owner);
        }

        URL cssUrl = GroupDialogHelper.class.getResource("/css/style.css");
        if (cssUrl != null) {
            dialog.getDialogPane().getStylesheets().add(cssUrl.toExternalForm());
        }

        ButtonType btnSaveType = new ButtonType(existing == null ? "Créer le groupe" : "Enregistrer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnSaveType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(14);
        grid.setStyle("-fx-padding: 20;");
        grid.setPrefWidth(540);

        TextField txtName = new TextField(existing != null ? existing.getName() : "");
        txtName.setPromptText("Ex : Informatique Groupe A");
        txtName.setStyle("-fx-background-radius: 6px; -fx-padding: 8;");

        TextField txtSection = new TextField(existing != null ? existing.getSection() : "");
        txtSection.setPromptText("Ex : II-BDCC");
        txtSection.setStyle("-fx-background-radius: 6px; -fx-padding: 8;");

        TextField txtYear = new TextField(existing != null && existing.getYear() != null ? existing.getYear() : "2025-2026");
        txtYear.setPromptText("Ex : 2025-2026");
        txtYear.setStyle("-fx-background-radius: 6px; -fx-padding: 8;");

        TextField txtEtablissement = new TextField(existing != null ? existing.getEtablissement() : "");
        txtEtablissement.setPromptText("Ex : ENSET Mohammedia");
        txtEtablissement.setStyle("-fx-background-radius: 6px; -fx-padding: 8;");

        String initialTheme = (existing != null && existing.getTheme() != null && !existing.getTheme().isBlank())
                ? existing.getTheme()
                : DEFAULT_THEME;
        SimpleStringProperty selectedTheme = new SimpleStringProperty(initialTheme);

        HBox themeSwatches = new HBox(8);
        themeSwatches.setAlignment(Pos.CENTER_LEFT);
        List<Button> swatchButtons = new ArrayList<>();

        for (String themeHex : THEME_COLORS) {
            Button swatch = new Button();
            swatch.getStyleClass().add("color-swatch");
            swatch.setStyle("-fx-background-color: " + themeHex + ";");

            Runnable updateSwatchVisual = () -> {
                if (themeHex.equalsIgnoreCase(selectedTheme.get())) {
                    if (!swatch.getStyleClass().contains("color-swatch-selected")) {
                        swatch.getStyleClass().add("color-swatch-selected");
                    }
                    FontIcon check = new FontIcon(Feather.CHECK);
                    check.setIconColor(javafx.scene.paint.Color.WHITE);
                    check.setIconSize(14);
                    swatch.setGraphic(check);
                } else {
                    swatch.getStyleClass().remove("color-swatch-selected");
                    swatch.setGraphic(null);
                }
            };

            swatch.setOnAction(_ -> {
                selectedTheme.set(themeHex);
                swatchButtons.forEach(b -> ((Runnable) b.getUserData()).run());
            });

            swatch.setUserData(updateSwatchVisual);
            swatchButtons.add(swatch);
            updateSwatchVisual.run();
            themeSwatches.getChildren().add(swatch);
        }

        Label lblLogoRowTitle = new Label("Logo du groupe :");
        GridPane.setValignment(lblLogoRowTitle, VPos.TOP);

        ImageUploadBox imageUploadBox = new ImageUploadBox(
                "Logo du groupe",
                "Format recommandé : PNG ou JPG carré",
                ImageUploadBox.DisplayMode.SQUARE
        );

        if (existing != null && existing.getLogoUrl() != null && !existing.getLogoUrl().isBlank()) {
            File currentFile = resolveLogoFile(existing.getLogoUrl(), imageStorageService);
            if (currentFile != null) {
                imageUploadBox.setInitialImage(currentFile, existing.getLogoUrl());
            }
        }

        imageUploadBox.setOnChange(() -> Platform.runLater(() -> {
            if (dialog.getDialogPane().getScene() != null && dialog.getDialogPane().getScene().getWindow() != null) {
                dialog.getDialogPane().getScene().getRoot().applyCss();
                dialog.getDialogPane().getScene().getRoot().layout();
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
            }
        }));

        grid.add(new Label("Nom du groupe * :"), 0, 0); grid.add(txtName, 1, 0);
        grid.add(new Label("Filière * :"), 0, 1); grid.add(txtSection, 1, 1);
        grid.add(new Label("Année universitaire :"), 0, 2); grid.add(txtYear, 1, 2);
        grid.add(new Label("Établissement :"), 0, 3); grid.add(txtEtablissement, 1, 3);
        grid.add(new Label("Couleur du thème * :"), 0, 4); grid.add(themeSwatches, 1, 4);
        grid.add(lblLogoRowTitle, 0, 5); grid.add(imageUploadBox, 1, 5);

        dialog.getDialogPane().setContent(grid);

        dialog.setOnShown(_ -> Platform.runLater(() -> {
            if (dialog.getDialogPane().getScene() != null && dialog.getDialogPane().getScene().getWindow() != null) {
                dialog.getDialogPane().getScene().getRoot().applyCss();
                dialog.getDialogPane().getScene().getRoot().layout();
                dialog.getDialogPane().getScene().getWindow().sizeToScene();
            }
            txtName.requestFocus();
        }));

        Optional<ButtonType> clickResult = dialog.showAndWait();
        if (clickResult.isPresent() && clickResult.get() == btnSaveType) {
            if (txtName.getText().isBlank()) {
                notificationService.showWarning("Champ requis", "Le nom du groupe est obligatoire.");
                return Optional.empty();
            }
            Group g = existing != null ? existing : new Group();
            g.setName(txtName.getText().trim());
            g.setSection(txtSection.getText().trim());
            g.setYear(txtYear.getText().trim());
            g.setEtablissement(txtEtablissement.getText().trim());
            g.setTheme(selectedTheme.get());

            Group saved;
            if (imageUploadBox.isRemoved()) {
                g.setLogoUrl(null);
                saved = groupService.saveGroup(g, null);
            } else if (imageUploadBox.getFile() != null) {
                saved = groupService.saveGroup(g, imageUploadBox.getFile());
            } else {
                saved = groupService.saveGroup(g, null);
            }

            notificationService.showSuccess(
                    "Groupe enregistré",
                    "Le groupe « " + saved.getName() + " » a été " + (existing == null ? "créé" : "mis à jour") + " avec succès."
            );
            return Optional.of(saved);
        }
        return Optional.empty();
    }

    public static boolean confirmAndDeleteGroup(Group group,
                                                GroupService groupService,
                                                NotificationService notificationService) {
        if (group == null) return false;
        String message = """
                Êtes-vous sûr de vouloir supprimer définitivement le groupe « %s » ?

                Cette action est irréversible et supprimera toutes les données associées :
                • Les inscriptions et la liste des étudiants du groupe
                • L'ensemble des évaluations, sujets PDF et copies scannées.""".formatted(group.getName());

        if (!notificationService.confirm(
                "Supprimer le groupe",
                "Confirmation de suppression du groupe",
                message,
                "Supprimer définitivement",
                "Annuler"
        )) {
            return false;
        }

        try {
            groupService.deleteGroup(group.getId());
            notificationService.showSuccess("Groupe supprimé", "Le groupe « " + group.getName() + " » a été supprimé.");
            return true;
        } catch (Exception e) {
            log.error("Échec de la suppression du groupe", e);
            notificationService.showError("Erreur", "Impossible de supprimer le groupe : " + e.getMessage());
            return false;
        }
    }
}

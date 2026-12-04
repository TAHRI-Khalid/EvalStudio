package tk.tahri.eval.desktop.ui.util;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.model.Question;
import tk.tahri.eval.desktop.service.EvaluationService;
import tk.tahri.eval.desktop.ui.NotificationService;

import java.net.URL;
import java.util.List;
import java.util.Optional;

/**
 * Boîtes de dialogue et actions réutilisables pour créer, dupliquer, réinitialiser ou supprimer une évaluation.
 */
public final class EvaluationDialogHelper {

    private static final Logger log = LoggerFactory.getLogger(EvaluationDialogHelper.class);

    private EvaluationDialogHelper() {
    }

    public static Optional<Evaluation> showCreateEvaluationDialog(Group group,
                                                                  Window owner,
                                                                  EvaluationService evaluationService,
                                                                  NotificationService notificationService) {
        if (group == null) {
            notificationService.showWarning("Sélection requise", "Veuillez d'abord sélectionner un groupe.");
            return Optional.empty();
        }

        Dialog<Evaluation> dialog = new Dialog<>();
        dialog.setTitle("Nouvelle Évaluation");
        dialog.setHeaderText("Création d'une évaluation pour " + group.getName());
        if (owner != null) {
            dialog.initOwner(owner);
        }

        URL cssUrl = EvaluationDialogHelper.class.getResource("/css/style.css");
        if (cssUrl != null) {
            dialog.getDialogPane().getStylesheets().add(cssUrl.toExternalForm());
        }

        ButtonType btnCreateType = new ButtonType("Créer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnCreateType, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(16));

        TextField txtName = new TextField("Contrôle Continu 1");
        txtName.setPromptText("Ex : Contrôle Continu 1 ou Examen Final");
        txtName.setPrefWidth(320);

        ComboBox<String> comboType = new ComboBox<>();
        comboType.getItems().addAll(Evaluation.TYPE_CONTROLE_CONTINU, Evaluation.TYPE_FIN_MODULE);
        comboType.setValue(Evaluation.TYPE_CONTROLE_CONTINU);
        comboType.setMaxWidth(Double.MAX_VALUE);

        grid.add(new Label("Intitulé de l'évaluation * :"), 0, 0);
        grid.add(txtName, 1, 0);
        grid.add(new Label("Type d'évaluation * :"), 0, 1);
        grid.add(comboType, 1, 1);

        dialog.getDialogPane().setContent(grid);
        dialog.setOnShown(_ -> Platform.runLater(() -> {
            txtName.requestFocus();
            txtName.selectAll();
        }));

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == btnCreateType && !txtName.getText().isBlank()) {
                return evaluationService.createEvaluation(group.getId(), txtName.getText().trim(), comboType.getValue());
            }
            return null;
        });

        return dialog.showAndWait();
    }

    public static Optional<Evaluation> duplicateEvaluation(Evaluation source,
                                                           EvaluationService evaluationService,
                                                           NotificationService notificationService) {
        if (source == null || source.getGroupId() == null) return Optional.empty();
        try {
            String baseName = source.getDesignation() != null ? source.getDesignation().trim() : "Évaluation";
            String copyName = baseName + " (copie)";
            Evaluation created = evaluationService.createEvaluation(source.getGroupId(), copyName, source.getType());
            created.setDuration(source.getDuration());
            created.setSameScore(source.isSameScore());
            created.setDefaultScoreIfCorrect(source.getDefaultScoreIfCorrect());
            created.setDefaultScoreIfEmpty(source.getDefaultScoreIfEmpty());
            created.setDefaultScoreIfIncorrect(source.getDefaultScoreIfIncorrect());
            created.setQuestionShuffle(source.isQuestionShuffle());
            created.setAnswersShuffle(source.isAnswersShuffle());
            created.setColumnCount(source.getColumnCount());
            created.setDoubleSided(source.isDoubleSided());
            created.setState(EvaluationState.CONCEPTION);

            List<Question> sourceQuestions = source.getQuestions();
            if (sourceQuestions != null && !sourceQuestions.isEmpty()) {
                created.setQuestions(evaluationService.cloneQuestions(sourceQuestions, null, null, null));
            }
            Evaluation saved = evaluationService.saveEvaluation(created);
            notificationService.showSuccess("Évaluation dupliquée", "Copie créée en mode conception : « " + saved.getDesignation() + " ».");
            return Optional.of(saved);
        } catch (Exception e) {
            log.error("Échec de la duplication de l'évaluation", e);
            notificationService.showError("Erreur", "Impossible de dupliquer l'évaluation : " + e.getMessage());
            return Optional.empty();
        }
    }

    public static boolean confirmAndDeleteEvaluation(Evaluation selected,
                                                     EvaluationService evaluationService,
                                                     NotificationService notificationService) {
        if (selected == null) return false;

        String message = """
                Êtes-vous sûr de vouloir supprimer définitivement l'évaluation « %s » ?

                Cette action est irréversible et supprimera l'intégralité des données associées :
                • Les questions, réponses et barèmes de l'épreuve
                • Les documents PDF générés et les codes-barres
                • Les copies scannées et les corrections associées.""".formatted(selected.getDesignation());

        if (!notificationService.confirm(
                "Supprimer l'évaluation",
                "Confirmation de suppression de l'évaluation",
                message,
                "Supprimer définitivement",
                "Annuler"
        )) {
            return false;
        }

        try {
            evaluationService.deleteEvaluation(selected.getId());
            notificationService.showSuccess(
                    "Évaluation supprimée",
                    "L'évaluation « " + selected.getDesignation() + " » a été supprimée avec succès."
            );
            return true;
        } catch (Exception e) {
            log.error("Échec de la suppression de l'évaluation", e);
            notificationService.showError("Erreur", "Impossible de supprimer l'évaluation : " + e.getMessage());
            return false;
        }
    }

    public static boolean confirmAndResetToConception(Evaluation selected,
                                                      EvaluationService evaluationService,
                                                      NotificationService notificationService) {
        if (selected == null) return false;

        String message = """
                Attention : cette action va repasser l'évaluation « %s » en mode conception.

                Toutes les données de production associées seront DÉFINITIVEMENT supprimées :
                • Le document PDF des copies générées
                • Les grilles de copies et codes-barres étudiants
                • Les scans importés et les corrections optiques
                • Toutes les notes et statistiques calculées

                Les questions, réponses et paramètres de conception seront intégralement conservés.

                Souhaitez-vous continuer ?""".formatted(selected.getDesignation());

        if (!notificationService.confirm(
                "Réinitialiser la production",
                "Retourner en mode conception",
                message
        )) {
            return false;
        }

        try {
            evaluationService.resetToConception(selected.getId());
            notificationService.showSuccess(
                    "Mode conception restauré",
                    "L'évaluation a été réinitialisée en mode conception. Vous pouvez désormais modifier les questions et barèmes."
            );
            return true;
        } catch (Exception e) {
            log.error("Échec de la réinitialisation en mode conception", e);
            notificationService.showError("Erreur", "Impossible de réinitialiser l'évaluation : " + e.getMessage());
            return false;
        }
    }
}

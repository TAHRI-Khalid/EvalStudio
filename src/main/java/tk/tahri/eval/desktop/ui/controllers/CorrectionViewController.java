package tk.tahri.eval.desktop.ui.controllers;

import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.control.*;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppPreferences;
import tk.tahri.eval.desktop.document.dto.QuestionStatistics;
import tk.tahri.eval.desktop.document.dto.StudentGrade;
import tk.tahri.eval.desktop.document.services.DocumentProcessingService;
import tk.tahri.eval.desktop.document.services.DocumentProcessingService.ProcessingResult;
import tk.tahri.eval.desktop.document.services.DocumentService;
import tk.tahri.eval.desktop.document.services.GradeService;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.service.EvaluationService;
import tk.tahri.eval.desktop.service.GroupService;
import tk.tahri.eval.desktop.ui.NotificationService;
import tk.tahri.eval.desktop.ui.util.TaskProgressDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

public class CorrectionViewController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(CorrectionViewController.class);

    // Vue Tableau de bord de l'évaluation
    @FXML private VBox dashboardView;
    @FXML private Label lblActiveEvalTitle;
    @FXML private Label lblActiveEvalSubtitle;
    @FXML private Label lblActiveEvalState;
    @FXML private Button btnResetToConception;
    @FXML private Button btnOpenPdfFromDashboard;

    @FXML private Button btnStartCorrection;

    @FXML private VBox progressBox;
    @FXML private ProgressBar progressBar;
    @FXML private Label lblProgressStatus;

    @FXML private Label lblAverage;
    @FXML private Label lblMin;
    @FXML private Label lblMax;
    @FXML private Label lblTotalCopies;
    @FXML private Label lblSuccessRate;
    @FXML private Label lblMedianStd;
    @FXML private TextField txtSearchGrade;

    @FXML private TableView<StudentGrade> gradesTable;
    @FXML private TableColumn<StudentGrade, String> colMatricule;
    @FXML private TableColumn<StudentGrade, String> colNom;
    @FXML private TableColumn<StudentGrade, String> colPrenom;
    @FXML private TableColumn<StudentGrade, String> colQuestions;
    @FXML private TableColumn<StudentGrade, Double> colScore;
    @FXML private TableColumn<StudentGrade, Void> colAction;

    @FXML private Button btnExportExcel;
    @FXML private Button btnExportPdfReport;
    @FXML private Button btnViewAnnotatedPdf;

    // 3. Onglets & Analyse par question
    @FXML private TextField txtSearchQuestion;
    @FXML private Label lblQuestionsSummary;
    @FXML private Button btnExportQuestionsExcel;

    @FXML private TableView<QuestionStatistics> questionsTable;
    @FXML private TableColumn<QuestionStatistics, Integer> colQNumber;
    @FXML private TableColumn<QuestionStatistics, String> colQContent;
    @FXML private TableColumn<QuestionStatistics, Long> colQCorrect;
    @FXML private TableColumn<QuestionStatistics, Long> colQEmpty;
    @FXML private TableColumn<QuestionStatistics, Long> colQIncorrect;
    @FXML private TableColumn<QuestionStatistics, Long> colQTotal;
    @FXML private TableColumn<QuestionStatistics, Double> colQSuccessRate;

    private final GroupService groupService;
    private final EvaluationService evaluationService;
    private final DocumentProcessingService documentProcessingService;
    private final DocumentService documentService;
    private final GradeService gradeService;
    private final NotificationService notificationService;
    private final AppPreferences appPreferences;
    private final MainLayoutController mainLayoutController;
    private FilteredList<StudentGrade> filteredGradesList;
    private SortedList<StudentGrade> sortedGradesList;

    private ObservableList<QuestionStatistics> questionStatisticsList = FXCollections.observableArrayList();
    private FilteredList<QuestionStatistics> filteredQuestionsList;
    private SortedList<QuestionStatistics> sortedQuestionsList;

    private Group currentGroup;
    private Evaluation currentEvaluation;
    private double currentTotalMaxScore = 0.0;
    private ObservableList<StudentGrade> studentGradesList = FXCollections.observableArrayList();

    public CorrectionViewController(GroupService groupService,
                                    EvaluationService evaluationService,
                                    DocumentProcessingService documentProcessingService,
                                    DocumentService documentService,
                                    GradeService gradeService,
                                    NotificationService notificationService,
                                    AppPreferences appPreferences,
                                    MainLayoutController mainLayoutController) {
        this.groupService = groupService;
        this.evaluationService = evaluationService;
        this.documentProcessingService = documentProcessingService;
        this.documentService = documentService;
        this.gradeService = gradeService;
        this.notificationService = notificationService;
        this.appPreferences = appPreferences;
        this.mainLayoutController = mainLayoutController;
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        this.studentGradesList = FXCollections.observableArrayList();
        this.questionStatisticsList = FXCollections.observableArrayList();
        setupTableColumns();
        setupQuestionsTable();
        setupIcons();
        setupListeners();
    }

    private void setupTableColumns() {
        colMatricule.setCellValueFactory(c -> {
            StudentGrade g = c != null ? c.getValue() : null;
            return new SimpleStringProperty(g != null && g.matriculation() != null ? g.matriculation() : "");
        });
        colNom.setCellValueFactory(c -> {
            StudentGrade g = c != null ? c.getValue() : null;
            return new SimpleStringProperty(g != null && g.lastName() != null ? g.lastName() : "");
        });
        colPrenom.setCellValueFactory(c -> {
            StudentGrade g = c != null ? c.getValue() : null;
            return new SimpleStringProperty(g != null && g.firstName() != null ? g.firstName() : "");
        });
        colQuestions.setCellValueFactory(c -> {
            StudentGrade g = c != null ? c.getValue() : null;
            if (g == null) return new SimpleStringProperty("");
            return new SimpleStringProperty(g.correctedQuestions() + " / " + g.totalQuestions());
        });
        colScore.setCellValueFactory(c -> {
            StudentGrade g = c != null ? c.getValue() : null;
            return new SimpleObjectProperty<>(g != null ? g.score() : null);
        });
        colScore.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Double item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(empty ? null : "-");
                    setGraphic(null);
                    setStyle("");
                } else {
                    setText(String.format("%.2f", item));
                    setGraphic(null);
                    if (item + 1e-9 >= getPassThreshold()) {
                        setStyle("-fx-text-fill: #1b8744; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #ba1a1a; -fx-font-weight: bold;");
                    }
                }
            }
        });

        colAction.setCellFactory(col -> new TableCell<>() {
            private final Button btnCopy = new Button("Copie");

            {
                btnCopy.getStyleClass().add("card-action-btn");
                btnCopy.setStyle("-fx-text-fill: #004faa; -fx-font-size: 11px;");
                btnCopy.setGraphic(new FontIcon(Feather.FILE));
                btnCopy.setOnAction(e -> {
                    TableRow<StudentGrade> row = getTableRow();
                    StudentGrade grade = row != null ? row.getItem() : null;
                    if (grade == null && getIndex() >= 0 && getTableView() != null && getIndex() < getTableView().getItems().size()) {
                        grade = getTableView().getItems().get(getIndex());
                    }
                    if (grade != null) {
                        viewIndividualCopy(grade);
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                    setText(null);
                } else {
                    TableRow<StudentGrade> row = getTableRow();
                    StudentGrade grade = row != null ? row.getItem() : null;
                    if (grade == null && getIndex() >= 0 && getTableView() != null && getIndex() < getTableView().getItems().size()) {
                        grade = getTableView().getItems().get(getIndex());
                    }
                    if (grade != null) {
                        btnCopy.setDisable(grade.correctedPages() == 0);
                        setGraphic(btnCopy);
                    } else {
                        setGraphic(null);
                    }
                    setText(null);
                }
            }
        });

        gradesTable.setRowFactory(tv -> {
            TableRow<StudentGrade> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && (!row.isEmpty())) {
                    StudentGrade rowData = row.getItem();
                    if (rowData != null && rowData.correctedPages() > 0) {
                        viewIndividualCopy(rowData);
                    }
                }
            });
            return row;
        });

        filteredGradesList = new FilteredList<>(studentGradesList, p -> true);
        sortedGradesList = new SortedList<>(filteredGradesList);
        sortedGradesList.comparatorProperty().bind(gradesTable.comparatorProperty());
        gradesTable.setItems(sortedGradesList);
    }

    private void setupQuestionsTable() {
        if (questionsTable == null) return;

        colQNumber.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().questionNumber() : null));
        colQNumber.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Integer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText("Q" + item);
                    setStyle("-fx-font-weight: bold; -fx-alignment: CENTER;");
                }
            }
        });

        colQContent.setCellValueFactory(c -> new SimpleStringProperty(c != null && c.getValue() != null && c.getValue().content() != null ? c.getValue().content() : ""));
        colQContent.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                } else {
                    setText(item);
                    setTooltip(new Tooltip(item));
                }
            }
        });

        colQCorrect.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().correctCount() : 0L));
        colQCorrect.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Long item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.valueOf(item));
                    setStyle("-fx-font-weight: bold; -fx-text-fill: #1b8744; -fx-alignment: CENTER;");
                }
            }
        });

        colQEmpty.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().emptyCount() : 0L));
        colQEmpty.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Long item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.valueOf(item));
                    setStyle("-fx-font-weight: 600; -fx-text-fill: #b45309; -fx-alignment: CENTER;");
                }
            }
        });

        colQIncorrect.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().incorrectCount() : 0L));
        colQIncorrect.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Long item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.valueOf(item));
                    setStyle("-fx-font-weight: bold; -fx-text-fill: #ba1a1a; -fx-alignment: CENTER;");
                }
            }
        });

        colQTotal.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().totalEvaluated() : 0L));
        colQTotal.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Long item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(String.valueOf(item));
                    setStyle("-fx-alignment: CENTER; -fx-font-weight: 600;");
                }
            }
        });

        colQSuccessRate.setCellValueFactory(c -> new SimpleObjectProperty<>(c != null && c.getValue() != null ? c.getValue().successRate() : 0.0));
        colQSuccessRate.setCellFactory(col -> new TableCell<>() {
            private final ProgressBar bar = new ProgressBar(0.0);
            private final Label label = new Label();
            private final HBox container = new HBox(8, bar, label);

            {
                container.setAlignment(Pos.CENTER_LEFT);
                bar.setPrefWidth(70);
                bar.setMaxWidth(70);
            }

            @Override
            protected void updateItem(Double item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    label.setText(String.format("%.1f %%", item));
                    bar.setProgress(item / 100.0);
                    if (item >= 50.0) {
                        label.setStyle("-fx-font-weight: bold; -fx-text-fill: #1b8744;");
                        bar.setStyle("-fx-accent: #1b8744;");
                    } else {
                        label.setStyle("-fx-font-weight: bold; -fx-text-fill: #ba1a1a;");
                        bar.setStyle("-fx-accent: #ba1a1a;");
                    }
                    setGraphic(container);
                    setText(null);
                }
            }
        });

        filteredQuestionsList = new FilteredList<>(questionStatisticsList, p -> true);
        sortedQuestionsList = new SortedList<>(filteredQuestionsList);
        sortedQuestionsList.comparatorProperty().bind(questionsTable.comparatorProperty());
        questionsTable.setItems(sortedQuestionsList);

        if (txtSearchQuestion != null) {
            txtSearchQuestion.textProperty().addListener((obs, oldVal, newVal) -> updateQuestionsFilterPredicate());
        }
    }

    private void updateQuestionsFilterPredicate() {
        if (filteredQuestionsList == null) return;
        String search = (txtSearchQuestion != null && txtSearchQuestion.getText() != null)
                ? txtSearchQuestion.getText().trim().toLowerCase() : "";

        filteredQuestionsList.setPredicate(qs -> {
            if (qs == null) return false;
            if (search.isEmpty()) return true;
            String numStr = "q" + qs.questionNumber();
            String numOnly = String.valueOf(qs.questionNumber());
            String content = qs.content() != null ? qs.content().toLowerCase() : "";
            return numStr.contains(search) || numOnly.contains(search) || content.contains(search);
        });
    }

    private void setupIcons() {
        if (btnResetToConception != null) {
            FontIcon resetIcon = new FontIcon(Feather.ROTATE_CCW);
            resetIcon.setIconColor(javafx.scene.paint.Color.web("#ba1a1a"));
            btnResetToConception.setGraphic(resetIcon);
            btnResetToConception.setTooltip(new Tooltip("Repasser en mode conception (supprime les copies, scans et notes)"));
        }
        if (btnOpenPdfFromDashboard != null) btnOpenPdfFromDashboard.setGraphic(new FontIcon(Feather.FILE_TEXT));
        if (btnStartCorrection != null) btnStartCorrection.setGraphic(new FontIcon(Feather.CHECK_CIRCLE));
        if (btnExportExcel != null) {
            btnExportExcel.setGraphic(new FontIcon(Feather.FILE_TEXT));
            btnExportExcel.setTooltip(new Tooltip("Exporter le Procès-Verbal de notes en format Excel (.xlsx)"));
        }
        if (btnExportPdfReport != null) {
            btnExportPdfReport.setGraphic(new FontIcon(Feather.PRINTER));
            btnExportPdfReport.setTooltip(new Tooltip("Exporter le Procès-Verbal de notes en format PDF (.pdf)"));
        }
        if (btnViewAnnotatedPdf != null) btnViewAnnotatedPdf.setGraphic(new FontIcon(Feather.CHECK_SQUARE));
        if (btnExportQuestionsExcel != null) btnExportQuestionsExcel.setGraphic(new FontIcon(Feather.FILE_TEXT));
    }

    private void setupListeners() {
        gradesTable.getSelectionModel().selectedItemProperty().addListener((_, _, n) -> {
            if (n != null && currentGroup != null && mainLayoutController != null) {
                mainLayoutController.setStatus("Étudiant sélectionné : " + n.fullName() + " • Note : " + (n.score() != null ? String.format("%.2f", n.score()) : "-"));
            }
        });

        if (txtSearchGrade != null) {
            txtSearchGrade.textProperty().addListener((_, _, _) -> updateFilterPredicate());
        }
    }

    private void updateFilterPredicate() {
        if (filteredGradesList == null) return;
        String search = (txtSearchGrade != null && txtSearchGrade.getText() != null)
                ? txtSearchGrade.getText().trim().toLowerCase() : "";

        filteredGradesList.setPredicate(grade -> {
            if (grade == null) return false;

            // Filtre par texte de recherche
            if (!search.isEmpty()) {
                String mat = grade.matriculation() != null ? grade.matriculation().toLowerCase() : "";
                String nom = grade.lastName() != null ? grade.lastName().toLowerCase() : "";
                String prenom = grade.firstName() != null ? grade.firstName().toLowerCase() : "";
                String full = grade.fullName().toLowerCase();
                return mat.contains(search) || nom.contains(search) || prenom.contains(search) || full.contains(search);
            }

            return true;
        });
    }

    public void openEvaluation(Group group, String evaluationId) {
        this.currentGroup = group;
        Evaluation target = evaluationId != null ? evaluationService.getEvaluation(evaluationId) : null;
        if (target == null) {
            returnToEvaluationsTab();
            return;
        }
        this.currentEvaluation = target;

        if (lblActiveEvalTitle != null) {
            lblActiveEvalTitle.setText("Correction & Résultats");
        }
        if (lblActiveEvalSubtitle != null) {
            lblActiveEvalSubtitle.setText("Tableau de bord de l'évaluation • Notes, copies corrigées et analyse statistique");
        }
        updateActiveEvalStateBadge(target.getState());

        loadDashboard(target.getId());
        if (mainLayoutController != null) {
            mainLayoutController.setActiveEvaluation(target);
        }
    }

    private void returnToEvaluationsTab() {
        String groupId = currentGroup != null ? currentGroup.getId()
                : (currentEvaluation != null ? currentEvaluation.groupId() : null);
        this.currentEvaluation = null;
        clearDashboard();
        if (mainLayoutController != null) {
            mainLayoutController.clearActiveEvaluation();
            if (groupId != null) {
                mainLayoutController.showEvaluationsForGroup(groupId);
            } else {
                mainLayoutController.showGroupsView();
            }
        }
    }

    private void updateActiveEvalStateBadge(EvaluationState state) {
        if (lblActiveEvalState == null) return;
        if (state == null) {
            lblActiveEvalState.setText("");
            lblActiveEvalState.setStyle("");
            return;
        }
        switch (state) {
            case PRINTED -> {
                lblActiveEvalState.setText("Prêt pour impression");
                lblActiveEvalState.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #92400e;");
            }
            case ARCHIVED -> {
                lblActiveEvalState.setText("Copies scannées / Noté");
                lblActiveEvalState.setStyle("-fx-background-color: #d1fae5; -fx-text-fill: #065f46;");
            }
            case CONCEPTION -> {
                lblActiveEvalState.setText(state.name());
                lblActiveEvalState.setStyle("-fx-background-color: #e2e8f0; -fx-text-fill: #334155;");
            }
        }
    }

    public Evaluation getSelectedEvaluation() {
        return currentEvaluation;
    }

    private javafx.stage.Window getWindow() {
        if (dashboardView != null && dashboardView.getScene() != null) {
            return dashboardView.getScene().getWindow();
        }
        return null;
    }

    @FXML
    public void onStartCorrection() {
        Evaluation eval = currentEvaluation;
        if (eval == null) {
            notificationService.showWarning("Évaluation requise", "Veuillez sélectionner une évaluation.");
            return;
        }
        if (currentGroup == null) {
            notificationService.showWarning("Groupe requis", "Veuillez d'abord sélectionner un groupe.");
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sélectionner le fichier des copies scannées");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Fichiers PDF ou Images (*.pdf, *.png, *.jpg)", "*.pdf", "*.png", "*.jpg", "*.jpeg"));
        File scanFile = chooser.showOpenDialog(getWindow());
        if (scanFile == null) {
            return;
        }

        if (btnStartCorrection != null) btnStartCorrection.setDisable(true);
        if (progressBox != null) {
            progressBox.setVisible(true);
            progressBox.setManaged(true);
        }
        if (progressBar != null) {
            progressBar.setVisible(true);
            progressBar.setProgress(0.0);
        }
        if (lblProgressStatus != null) {
            lblProgressStatus.setVisible(true);
            lblProgressStatus.setText("Initialisation de la reconnaissance optique de " + scanFile.getName() + "...");
        }

        TaskProgressDialog progressDialog = new TaskProgressDialog(
                getWindow(),
                "Correction optique",
                "Reconnaissance optique des copies (" + scanFile.getName() + ")",
                Feather.CHECK_CIRCLE
        );
        progressDialog.show();

        Task<ProcessingResult> task = new Task<>() {
            @Override
            protected ProcessingResult call() throws Exception {
                return documentProcessingService.processScanFile(
                        currentGroup.getId(),
                        eval.getId(),
                        scanFile,
                        tp -> {
                            progressDialog.update(tp);
                            Platform.runLater(() -> {
                                if (lblProgressStatus != null) {
                                    lblProgressStatus.setText(tp.stageTitle() + " • " + tp.currentDetail());
                                }
                                if (progressBar != null) {
                                    progressBar.setProgress(tp.progressRatio());
                                }
                            });
                        }
                );
            }
        };

        progressDialog.setOnCancel(() -> task.cancel(true));

        task.setOnCancelled(e -> {
            progressDialog.close();
            if (btnStartCorrection != null) btnStartCorrection.setDisable(false);
            if (progressBox != null) {
                progressBox.setVisible(false);
                progressBox.setManaged(false);
            }
            if (progressBar != null) progressBar.setVisible(false);
            if (lblProgressStatus != null) lblProgressStatus.setVisible(false);

            notificationService.showWarning("Correction interrompue", "L'analyse du fichier de scan a été annulée par l'utilisateur.");
            loadDashboard(eval.getId());
        });

        task.setOnSucceeded(e -> {
            progressDialog.close();
            if (btnStartCorrection != null) btnStartCorrection.setDisable(false);
            if (progressBox != null) {
                progressBox.setVisible(false);
                progressBox.setManaged(false);
            }
            if (progressBar != null) progressBar.setVisible(false);
            if (lblProgressStatus != null) lblProgressStatus.setVisible(false);
            ProcessingResult res = task.getValue();

            loadDashboard(eval.getId());
            Evaluation reloaded = evaluationService.getEvaluation(eval.getId());
            if (reloaded != null) {
                updateActiveEvalStateBadge(reloaded.getState());
            }

            notificationService.showSuccess("Correction terminée",
                    "Scan traité avec succès !\n" +
                    "Pages analysées : " + res.totalPages() + "\n" +
                    "Pages corrigées : " + res.correctedPages() + "\n" +
                    "Pages non reconnues : " + res.uncorrectedPages());
        });

        task.setOnFailed(e -> {
            progressDialog.close();
            if (btnStartCorrection != null) btnStartCorrection.setDisable(false);
            if (progressBox != null) {
                progressBox.setVisible(false);
                progressBox.setManaged(false);
            }
            if (progressBar != null) progressBar.setVisible(false);
            if (lblProgressStatus != null) lblProgressStatus.setVisible(false);
            Throwable ex = task.getException();
            log.error("Échec de la correction optique", ex);
            notificationService.showError("Erreur d'analyse", "Impossible de traiter le fichier : " + ex.getMessage());
        });

        Thread.startVirtualThread(task);
    }

    private void loadDashboard(String evaluationId) {
        if (currentGroup == null) return;

        Platform.runLater(() -> {
            try {
                var resp = gradeService.getGrades(currentGroup.getId(), evaluationId);
                this.currentTotalMaxScore = resp.totalMaxScore();
                double passThreshold = getPassThreshold();

                if (gradesTable != null) {
                    gradesTable.getSelectionModel().clearSelection();
                }
                studentGradesList.setAll(resp.students());

                var stats = resp.statistics();
                int totalStudents = resp.students().size();
                lblTotalCopies.setText(String.valueOf(totalStudents));

                long countPassed = resp.students().stream()
                        .filter(s -> s.score() != null && s.score() + 1e-9 >= passThreshold)
                        .count();
                long countScored = resp.students().stream()
                        .filter(s -> s.score() != null)
                        .count();

                if (countScored > 0) {
                    double rate = (countPassed * 100.0) / countScored;
                    if (lblSuccessRate != null) {
                        lblSuccessRate.setText(String.format("%.1f %%", rate));
                        if (rate >= 50.0) {
                            lblSuccessRate.setStyle("-fx-text-fill: -color-success-emphasis; -fx-font-weight: 800;");
                        } else {
                            lblSuccessRate.setStyle("-fx-text-fill: -color-danger-emphasis; -fx-font-weight: 800;");
                        }
                    }
                } else {
                    if (lblSuccessRate != null) {
                        lblSuccessRate.setText("-");
                        lblSuccessRate.setStyle("");
                    }
                }

                if (stats.average() != null) {
                    lblAverage.setText(currentTotalMaxScore > 0.0
                            ? String.format("%.2f / %s", stats.average(), formatScale(currentTotalMaxScore))
                            : String.format("%.2f", stats.average()));
                } else {
                    lblAverage.setText("-");
                }
                lblMin.setText(stats.min() != null ? String.format("%.2f", stats.min()) : "-");
                lblMax.setText(stats.max() != null ? String.format("%.2f", stats.max()) : "-");

                if (lblMedianStd != null) {
                    if (stats.median() != null && stats.stdDeviation() != null) {
                        lblMedianStd.setText(String.format("%.2f | %.2f", stats.median(), stats.stdDeviation()));
                    } else if (stats.median() != null) {
                        lblMedianStd.setText(String.format("%.2f", stats.median()));
                    } else {
                        lblMedianStd.setText("-");
                    }
                }

                boolean hasGrades = !resp.students().isEmpty();
                if (btnExportExcel != null) btnExportExcel.setDisable(!hasGrades);
                if (btnExportPdfReport != null) btnExportPdfReport.setDisable(!hasGrades);
                if (btnViewAnnotatedPdf != null) btnViewAnnotatedPdf.setDisable(!hasGrades);

                // Statistiques par question
                if (questionsTable != null) {
                    questionsTable.getSelectionModel().clearSelection();
                }
                questionStatisticsList.setAll(resp.questions());
                boolean hasQuestions = !resp.questions().isEmpty();
                if (btnExportQuestionsExcel != null) btnExportQuestionsExcel.setDisable(!hasQuestions);
                if (lblQuestionsSummary != null) {
                    if (hasQuestions) {
                        lblQuestionsSummary.setText(resp.questions().size() + " question(s) analysée(s)");
                    } else {
                        lblQuestionsSummary.setText("");
                    }
                }
                updateQuestionsFilterPredicate();
                updateFilterPredicate();

                if (gradesTable != null) {
                    gradesTable.refresh();
                }
                if (questionsTable != null) {
                    questionsTable.refresh();
                }
            } catch (Exception e) {
                log.error("Erreur lors du chargement des statistiques", e);
                clearDashboard();
            }
        });
    }

    private double getPassThreshold() {
        return currentTotalMaxScore > 0.0 ? currentTotalMaxScore * 0.5 : 10.0;
    }

    private String formatScale(double scale) {
        if (Math.abs(scale - Math.rint(scale)) < 1e-9) {
            return String.format("%.0f", scale);
        }
        return String.format("%.2f", scale);
    }

    private void clearDashboard() {
        this.currentTotalMaxScore = 0.0;
        if (gradesTable != null) gradesTable.getSelectionModel().clearSelection();
        if (questionsTable != null) questionsTable.getSelectionModel().clearSelection();
        studentGradesList.clear();
        questionStatisticsList.clear();
        if (txtSearchQuestion != null) txtSearchQuestion.clear();
        if (btnExportQuestionsExcel != null) btnExportQuestionsExcel.setDisable(true);
        if (lblQuestionsSummary != null) lblQuestionsSummary.setText("");

        lblTotalCopies.setText("0");
        lblAverage.setText("-");
        lblMin.setText("-");
        lblMax.setText("-");
        if (lblSuccessRate != null) {
            lblSuccessRate.setText("-");
            lblSuccessRate.setStyle("");
        }
        if (lblMedianStd != null) lblMedianStd.setText("-");
        if (txtSearchGrade != null) txtSearchGrade.clear();
        if (btnExportExcel != null) btnExportExcel.setDisable(true);
        if (btnExportPdfReport != null) btnExportPdfReport.setDisable(true);
        if (btnViewAnnotatedPdf != null) btnViewAnnotatedPdf.setDisable(true);
    }

    @FunctionalInterface
    private interface PdfBytesSupplier {
        byte[] generate() throws Exception;
    }

    private void generateAndOpenPdfAsync(String statusMessage,
                                         String tempFilePrefix,
                                         String viewerTitle,
                                         String errorMessagePrefix,
                                         String groupId,
                                         String evalId,
                                         PdfBytesSupplier generator) {
        mainLayoutController.setStatus(statusMessage);
        Thread.startVirtualThread(() -> {
            try {
                byte[] pdfBytes = generator.generate();
                File tempPdf = File.createTempFile(tempFilePrefix, ".pdf");
                tempPdf.deleteOnExit();
                try (FileOutputStream fos = new FileOutputStream(tempPdf)) {
                    fos.write(pdfBytes);
                }
                Platform.runLater(() -> mainLayoutController.openPdfViewer(
                        tempPdf,
                        viewerTitle,
                        () -> mainLayoutController.showCorrectionForEvaluation(groupId, evalId)
                ));
            } catch (Exception e) {
                log.error(errorMessagePrefix, e);
                Platform.runLater(() -> notificationService.showError("Erreur", errorMessagePrefix + " : " + e.getMessage()));
            }
        });
    }

    private void viewIndividualCopy(StudentGrade grade) {
        Evaluation eval = currentEvaluation;
        if (eval == null || grade == null || grade.assessmentId() == null || currentGroup == null) return;
        String groupId = currentGroup.getId();
        String evalId = eval.getId();
        String title = "Copie annotée : " + grade.fullName() + " (" + (grade.score() != null ? String.format("%.2f", grade.score()) : "-") + ")";
        generateAndOpenPdfAsync(
                "Génération du visualiseur pour : " + grade.fullName(),
                "copie_" + (grade.matriculation() != null ? grade.matriculation() : "etu") + "_",
                title,
                "Impossible de charger la copie corrigée",
                groupId,
                evalId,
                () -> documentService.generatePDFPaperAssessment(groupId, evalId, grade.assessmentId())
        );
    }

    @FXML
    public void onExportExcel() {
        Evaluation eval = currentEvaluation;
        if (eval == null || currentGroup == null) return;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Enregistrer le relevé de notes");
        chooser.setInitialFileName("Notes_" + eval.getDesignation().replaceAll("[^a-zA-Z0-9_-]", "_") + ".xlsx");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Fichier Excel (*.xlsx)", "*.xlsx"));

        File target = chooser.showSaveDialog(getWindow());
        if (target != null) {
            try {
                documentService.exportGradesToExcel(currentGroup.getId(), eval.getId(), target);
                notificationService.showSuccess("Export réussi", "Le fichier Excel a été généré avec succès :\n" + target.getName());
            } catch (Exception e) {
                log.error("Échec de l'export Excel", e);
                notificationService.showError("Erreur d'export", e.getMessage());
            }
        }
    }

    @FXML
    public void onExportPdfReport() {
        Evaluation eval = currentEvaluation;
        if (eval == null || currentGroup == null) return;
        String groupId = currentGroup.getId();
        String evalId = eval.getId();
        generateAndOpenPdfAsync(
                "Génération du PV de Notes...",
                "pv_notes_" + evalId + "_",
                "PV de Notes : " + eval.getDesignation(),
                "Impossible de générer le PV de notes",
                groupId,
                evalId,
                () -> documentService.generatePDFCorrectionReport(groupId, evalId)
        );
    }

    @FXML
    public void onViewAnnotatedPdf() {
        Evaluation eval = currentEvaluation;
        if (eval == null || currentGroup == null) return;
        String groupId = currentGroup.getId();
        String evalId = eval.getId();
        generateAndOpenPdfAsync(
                "Génération du livret complet des copies...",
                "copies_toutes_" + evalId + "_",
                "Toutes les copies annotées : " + eval.getDesignation(),
                "Aucune copie corrigée disponible pour l'instant",
                groupId,
                evalId,
                () -> documentService.generatePDFPaperAssessments(groupId, evalId)
        );
    }

    @FXML
    public void onResetToConception() {
        if (currentEvaluation == null) return;
        if (resetEvaluationToConception(currentEvaluation)) {
            returnToEvaluationsTab();
        }
    }

    public boolean resetEvaluationToConception(Evaluation eval) {
        if (eval == null) return false;

        String message = """
                Attention : cette action va repasser l'évaluation « %s » en mode conception.

                Toutes les données de production associées seront DÉFINITIVEMENT supprimées :
                • Le document PDF des copies générées
                • Les grilles de copies et codes-barres étudiants
                • Les scans importés et les corrections optiques
                • Toutes les notes et statistiques calculées

                Les questions, réponses et paramètres de conception seront intégralement conservés.

                Voulez-vous continuer ?""".formatted(eval.getDesignation());

        boolean confirmed = notificationService.confirm(
                "Réinitialiser la production",
                "Retourner en mode conception",
                message
        );

        if (!confirmed) return false;

        try {
            evaluationService.resetToConception(eval.getId());
            notificationService.showSuccess(
                    "Mode conception restauré",
                    "L'évaluation a été réinitialisée en mode conception. Toutes les données de production ont été supprimées."
            );
            return true;
        } catch (Exception e) {
            log.error("Erreur lors de la réinitialisation en mode conception de l'évaluation {}", eval.getId(), e);
            notificationService.showError("Erreur", "Impossible de réinitialiser l'évaluation : " + e.getMessage());
            return false;
        }
    }

    @FXML
    public void onOpenGeneratedPdf() {
        if (currentEvaluation != null) {
            openPdfForEvaluation(currentEvaluation);
        } else {
            notificationService.showWarning("Sélection requise", "Veuillez d'abord sélectionner une évaluation.");
        }
    }

    public void openPdfForEvaluation(Evaluation eval) {
        if (eval == null) return;
        File pdf = documentService.getGeneratedPdfFile(eval.getId());
        if (pdf != null && pdf.exists()) {
            String groupId = currentGroup != null ? currentGroup.getId() : eval.groupId();
            mainLayoutController.openPdfViewer(pdf, "Sujet : " + eval.getDesignation(),
                    () -> mainLayoutController.showCorrectionForEvaluation(groupId, eval.getId()));
        } else {
            notificationService.showWarning("Fichier introuvable", "Le sujet PDF n'a pas été trouvé pour cette évaluation.");
        }
    }
}

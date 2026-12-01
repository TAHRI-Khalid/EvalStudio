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
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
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

@Component
public class CorrectionViewController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(CorrectionViewController.class);

    // 1. Vue Sélection de l'évaluation
    @FXML private VBox evalSelectionView;
    @FXML private Label lblEvalCount;
    @FXML private ToggleButton btnViewList;
    @FXML private ToggleButton btnViewGrid;
    @FXML private ScrollPane evalCardsScroll;
    @FXML private FlowPane evalCardsFlowPane;
    @FXML private VBox cardsEmptyStateBox;

    @FXML private TableView<Evaluation> evaluationsTable;
    @FXML private TableColumn<Evaluation, String> colEvalDesignation;
    @FXML private TableColumn<Evaluation, String> colEvalType;
    @FXML private TableColumn<Evaluation, String> colEvalDate;
    @FXML private TableColumn<Evaluation, String> colEvalQuestions;
    @FXML private TableColumn<Evaluation, String> colEvalState;
    @FXML private TableColumn<Evaluation, Void> colEvalAction;

    // 2. Vue Tableau de bord de l'évaluation
    @FXML private VBox dashboardView;
    @FXML private Button btnBackToEvalsList;
    @FXML private Label lblActiveEvalTitle;
    @FXML private Label lblActiveEvalSubtitle;
    @FXML private Label lblActiveEvalState;
    @FXML private Button btnResetToConception;
    @FXML private Button btnOpenPdfFromDashboard;

    @FXML private VBox dropZone;
    @FXML private Label lblDropZone;
    @FXML private Button btnBrowseFile;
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
    @FXML private TabPane dashboardTabPane;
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

    private final ObservableList<QuestionStatistics> questionStatisticsList = FXCollections.observableArrayList();
    private FilteredList<QuestionStatistics> filteredQuestionsList;
    private SortedList<QuestionStatistics> sortedQuestionsList;

    private Group currentGroup;
    private Evaluation currentEvaluation;
    private double currentTotalMaxScore = 0.0;
    private File selectedScanFile;
    private final ObservableList<Evaluation> printedEvaluationsList = FXCollections.observableArrayList();
    private final ObservableList<StudentGrade> studentGradesList = FXCollections.observableArrayList();

    public CorrectionViewController(GroupService groupService,
                                    EvaluationService evaluationService,
                                    DocumentProcessingService documentProcessingService,
                                    DocumentService documentService,
                                    GradeService gradeService,
                                    NotificationService notificationService,
                                    AppPreferences appPreferences,
                                    @Lazy MainLayoutController mainLayoutController) {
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
        setupEvaluationsTable();
        setupViewToggle();
        setupTableColumns();
        setupQuestionsTable();
        setupIcons();
        setupDropZone();
        setupListeners();
        showSelectionView();
    }

    private void setupEvaluationsTable() {
        colEvalDesignation.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDesignation()));
        colEvalDesignation.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    setStyle("-fx-font-weight: bold; -fx-text-fill: #181c20;");
                }
            }
        });

        colEvalType.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getType() != null ? c.getValue().getType() : Evaluation.TYPE_CONTROLE_CONTINU
        ));
        colEvalType.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label badge = new Label(item);
                    badge.getStyleClass().add("tag-badge");
                    if (Evaluation.TYPE_FIN_MODULE.equals(item)) {
                        badge.setStyle("-fx-background-color: #fce8e6; -fx-text-fill: #c5221f;");
                    } else {
                        badge.setStyle("-fx-background-color: #e8f0fe; -fx-text-fill: #1a73e8;");
                    }
                    setGraphic(badge);
                    setText(null);
                }
            }
        });

        colEvalDate.setCellValueFactory(c -> {
            if (c.getValue() != null && c.getValue().getCreatedAt() != null) {
                return new SimpleStringProperty(
                        c.getValue().getCreatedAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                );
            }
            return new SimpleStringProperty("-");
        });

        colEvalQuestions.setCellValueFactory(c -> {
            int qCount = (c.getValue() != null && c.getValue().getQuestions() != null) ? c.getValue().getQuestions().size() : 0;
            return new SimpleStringProperty(qCount + " question" + (qCount > 1 ? "s" : ""));
        });

        colEvalState.setCellValueFactory(c -> {
            if (c.getValue() != null && c.getValue().getState() != null) {
                return new SimpleStringProperty(c.getValue().getState().name());
            }
            return new SimpleStringProperty("PRINTED");
        });
        colEvalState.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    Label badge = new Label();
                    badge.getStyleClass().add("tag-badge");
                    switch (item) {
                        case "PRINTED" -> {
                            badge.setText("Prêt pour impression");
                            badge.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #92400e;");
                        }
                        case "ARCHIVED" -> {
                            badge.setText("Copies scannées / Noté");
                            badge.setStyle("-fx-background-color: #d1fae5; -fx-text-fill: #065f46;");
                        }
                        default -> {
                            badge.setText(item);
                            badge.setStyle("-fx-background-color: #e2e8f0; -fx-text-fill: #334155;");
                        }
                    }
                    setGraphic(badge);
                    setText(null);
                }
            }
        });

        colEvalAction.setCellFactory(col -> new TableCell<>() {
            private final Button btnPdf = new Button();
            private final Button btnOpen = new Button("Ouvrir");
            private final HBox pane = new HBox(6, btnPdf, btnOpen);

            {
                pane.setAlignment(Pos.CENTER);

                btnPdf.getStyleClass().add("card-action-btn");
                btnPdf.setGraphic(new FontIcon(Feather.FILE_TEXT));
                btnPdf.setTooltip(new Tooltip("Voir le PDF généré"));
                btnPdf.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableView().getItems().get(getIndex());
                    if (eval != null) {
                        openPdfForEvaluation(eval);
                    }
                });

                btnOpen.getStyleClass().add("card-action-btn");
                btnOpen.setStyle("-fx-text-fill: #004faa; -fx-font-weight: bold;");
                btnOpen.setGraphic(new FontIcon(Feather.ARROW_RIGHT));
                btnOpen.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableView().getItems().get(getIndex());
                    if (eval != null) {
                        openEvaluationDashboard(eval);
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    setGraphic(pane);
                }
            }
        });

        // Un clic sur une évaluation dans le tableau ouvre directement son tableau de bord
        evaluationsTable.setRowFactory(tv -> {
            TableRow<Evaluation> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty()) {
                    openEvaluationDashboard(row.getItem());
                }
            });
            return row;
        });

        evaluationsTable.setItems(printedEvaluationsList);
    }

    private void setupViewToggle() {
        if (btnViewList == null || btnViewGrid == null) return;

        ToggleGroup viewGroup = new ToggleGroup();
        btnViewList.setToggleGroup(viewGroup);
        btnViewGrid.setToggleGroup(viewGroup);

        AppPreferences.ViewMode mode = appPreferences != null ? appPreferences.getCorrectionViewMode() : AppPreferences.ViewMode.LIST;
        if (mode == AppPreferences.ViewMode.GRID) {
            btnViewGrid.setSelected(true);
            applyViewMode(AppPreferences.ViewMode.GRID);
        } else {
            btnViewList.setSelected(true);
            applyViewMode(AppPreferences.ViewMode.LIST);
        }

        viewGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null) {
                if (oldVal != null) {
                    oldVal.setSelected(true);
                }
                return;
            }
            AppPreferences.ViewMode selectedMode = newVal == btnViewGrid ? AppPreferences.ViewMode.GRID : AppPreferences.ViewMode.LIST;
            applyViewMode(selectedMode);
            if (appPreferences != null) {
                appPreferences.setCorrectionViewMode(selectedMode);
            }
        });
    }

    private void applyViewMode(AppPreferences.ViewMode mode) {
        boolean isGrid = (mode == AppPreferences.ViewMode.GRID);
        if (evaluationsTable != null) {
            evaluationsTable.setVisible(!isGrid);
            evaluationsTable.setManaged(!isGrid);
        }
        if (evalCardsScroll != null) {
            evalCardsScroll.setVisible(isGrid);
            evalCardsScroll.setManaged(isGrid);
        }
        if (isGrid) {
            renderCards();
        }
    }

    private void renderCards() {
        if (evalCardsFlowPane == null) return;
        evalCardsFlowPane.getChildren().clear();

        if (printedEvaluationsList.isEmpty()) {
            if (cardsEmptyStateBox != null) {
                cardsEmptyStateBox.setVisible(true);
                cardsEmptyStateBox.setManaged(true);
            }
            return;
        }

        if (cardsEmptyStateBox != null) {
            cardsEmptyStateBox.setVisible(false);
            cardsEmptyStateBox.setManaged(false);
        }

        for (Evaluation eval : printedEvaluationsList) {
            evalCardsFlowPane.getChildren().add(createCorrectionCard(eval));
        }
    }

    private VBox createCorrectionCard(Evaluation eval) {
        VBox card = new VBox(10);
        card.getStyleClass().add("eval-card");

        // Titre sur toute la largeur (2 lignes allouées pour ne pas couper le texte)
        Label lblTitle = new Label(eval.getDesignation() != null ? eval.getDesignation() : "Sans nom");
        lblTitle.getStyleClass().add("eval-card-title");
        lblTitle.setWrapText(true);
        lblTitle.setAlignment(Pos.TOP_LEFT);
        lblTitle.setMaxWidth(Double.MAX_VALUE);
        lblTitle.setMinHeight(46);
        lblTitle.setMaxHeight(60);
        if (eval.getDesignation() != null && !eval.getDesignation().isBlank()) {
            lblTitle.setTooltip(new Tooltip(eval.getDesignation()));
        }

        // Badges : Statut DEVANT le Type
        Label lblState = new Label();
        lblState.getStyleClass().addAll("tag-badge", "eval-card-badge");
        if (eval.getState() == EvaluationState.PRINTED) {
            lblState.setText("Prêt pour scan");
            lblState.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #92400e;");
        } else if (eval.getState() == EvaluationState.ARCHIVED) {
            lblState.setText("Archivée");
            lblState.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: #475569;");
        } else {
            lblState.setText("En cours");
            lblState.setStyle("-fx-background-color: #e0f2fe; -fx-text-fill: #0369a1;");
        }

        Label lblType = new Label(eval.getType() != null ? eval.getType() : Evaluation.TYPE_CONTROLE_CONTINU);
        lblType.setStyle("-fx-background-color: -color-bg-subtle; -fx-text-fill: -color-fg-muted; -fx-padding: 2 6; -fx-background-radius: 4px; -fx-font-size: 11px;");

        HBox badgesRow = new HBox(8, lblState, lblType);
        badgesRow.setAlignment(Pos.CENTER_LEFT);

        // Informations & Métadonnées
        VBox detailsBox = new VBox(4);
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        String dateStr = eval.getCreatedAt() != null ? eval.getCreatedAt().format(dtf) : "-";
        int qCount = eval.getQuestions() != null ? eval.getQuestions().size() : 0;
        long durationMin = eval.getDuration() != null ? eval.getDuration().toMinutes() : 60;

        Label lblDate = new Label("📅 Date : " + dateStr);
        lblDate.getStyleClass().add("eval-card-meta");

        Label lblQuestions = new Label("❓ " + qCount + " question" + (qCount > 1 ? "s" : "") + " • Durée : " + durationMin + " min");
        lblQuestions.getStyleClass().add("eval-card-meta");

        Label lblOptions = new Label("📄 " + (eval.isDoubleSided() ? "Recto-Verso" : "Recto seul") + " • " + eval.getColumnCount() + " colonne" + (eval.getColumnCount() > 1 ? "s" : ""));
        lblOptions.getStyleClass().add("eval-card-meta");

        detailsBox.getChildren().addAll(lblDate, lblQuestions, lblOptions);

        // Corps de la carte (Body)
        VBox body = new VBox(10);
        body.getChildren().addAll(lblTitle, badgesRow, detailsBox);
        VBox.setVgrow(body, Priority.ALWAYS);

        // Pied de carte (Footer) avec menu kebab pour les actions
        HBox footer = new HBox(8);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.getStyleClass().add("eval-card-footer");

        Button btnMenu = new Button();
        btnMenu.getStyleClass().add("card-action-btn");
        FontIcon kebabIcon = new FontIcon(Feather.MORE_VERTICAL);
        kebabIcon.setIconSize(15);
        btnMenu.setGraphic(kebabIcon);
        btnMenu.setTooltip(new Tooltip("Actions de l'évaluation"));

        ContextMenu menu = new ContextMenu();

        MenuItem itemDashboard = new MenuItem("Tableau de bord & Correction");
        FontIcon dashIcon = new FontIcon(Feather.CHECK_CIRCLE);
        dashIcon.setIconSize(13);
        itemDashboard.setGraphic(dashIcon);
        itemDashboard.setOnAction(ev -> {
            ev.consume();
            openEvaluationDashboard(eval);
        });

        MenuItem itemPdf = new MenuItem("Voir le PDF de l'épreuve");
        FontIcon pdfIcon = new FontIcon(Feather.FILE_TEXT);
        pdfIcon.setIconSize(13);
        itemPdf.setGraphic(pdfIcon);
        itemPdf.setOnAction(ev -> {
            ev.consume();
            openPdfForEvaluation(eval);
        });

        MenuItem itemView = new MenuItem("Consulter le sujet (lecture seule)");
        FontIcon viewIcon = new FontIcon(Feather.EYE);
        viewIcon.setIconSize(13);
        itemView.setGraphic(viewIcon);
        itemView.setOnAction(ev -> {
            ev.consume();
            if (mainLayoutController != null) {
                mainLayoutController.openEvaluationBuilder(eval.getId());
            }
        });

        MenuItem itemReset = new MenuItem("Retourner en mode conception");
        FontIcon resetIcon = new FontIcon(Feather.ROTATE_CCW);
        resetIcon.setIconSize(13);
        resetIcon.setIconColor(javafx.scene.paint.Color.web("#ba1a1a"));
        itemReset.setGraphic(resetIcon);
        itemReset.setOnAction(ev -> {
            ev.consume();
            resetEvaluationToConception(eval);
        });

        menu.getItems().addAll(itemDashboard, itemPdf, itemView, itemReset);

        btnMenu.setOnAction(e -> {
            e.consume();
            if (menu.isShowing()) {
                menu.hide();
            } else {
                menu.show(btnMenu, Side.BOTTOM, 0, 0);
            }
        });

        footer.getChildren().add(btnMenu);
        footer.setOnMouseClicked(javafx.event.Event::consume);

        card.getChildren().addAll(body, footer);

        // Clic sur l'ensemble de la carte
        card.setOnMouseClicked(event -> openEvaluationDashboard(eval));

        return card;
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
        if (btnBackToEvalsList != null) btnBackToEvalsList.setGraphic(new FontIcon(Feather.ARROW_LEFT));
        if (btnResetToConception != null) {
            FontIcon resetIcon = new FontIcon(Feather.ROTATE_CCW);
            resetIcon.setIconColor(javafx.scene.paint.Color.web("#ba1a1a"));
            btnResetToConception.setGraphic(resetIcon);
            btnResetToConception.setTooltip(new Tooltip("Repasser en mode conception (supprime les copies, scans et notes)"));
        }
        if (btnOpenPdfFromDashboard != null) btnOpenPdfFromDashboard.setGraphic(new FontIcon(Feather.FILE_TEXT));
        if (btnBrowseFile != null) btnBrowseFile.setGraphic(new FontIcon(Feather.FOLDER));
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

    private void setupDropZone() {
        if (dropZone == null) return;
        dropZone.setOnDragOver(event -> {
            if (event.getGestureSource() != dropZone && event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY_OR_MOVE);
            }
            event.consume();
        });

        dropZone.setOnDragEntered(event -> {
            if (event.getGestureSource() != dropZone && event.getDragboard().hasFiles()) {
                if (!dropZone.getStyleClass().contains("drag-active")) {
                    dropZone.getStyleClass().add("drag-active");
                }
            }
            event.consume();
        });

        dropZone.setOnDragExited(event -> {
            dropZone.getStyleClass().remove("drag-active");
            event.consume();
        });

        dropZone.setOnDragDropped(event -> {
            dropZone.getStyleClass().remove("drag-active");
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles() && !db.getFiles().isEmpty()) {
                File file = db.getFiles().get(0);
                String name = file.getName().toLowerCase();
                if (name.endsWith(".pdf") || name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) {
                    setScanFile(file);
                    success = true;
                } else {
                    notificationService.showWarning("Format non supporté", "Veuillez glisser un fichier PDF ou une image (PNG/JPG).");
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });
    }

    private void setupListeners() {
        gradesTable.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
            if (n != null && currentGroup != null && mainLayoutController != null) {
                mainLayoutController.setStatus("Étudiant sélectionné : " + n.fullName() + " • Note : " + (n.score() != null ? String.format("%.2f", n.score()) : "-"));
            }
        });

        if (txtSearchGrade != null) {
            txtSearchGrade.textProperty().addListener((obs, oldVal, newVal) -> updateFilterPredicate());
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

    public void openEvaluationDashboard(Evaluation eval) {
        if (eval == null) return;
        this.currentEvaluation = eval;
        showDashboardView();

        if (lblActiveEvalTitle != null) {
            lblActiveEvalTitle.setText("Correction & Résultats");
        }
        if (lblActiveEvalSubtitle != null) {
            lblActiveEvalSubtitle.setText("Tableau de bord de l'évaluation • Notes, copies corrigées et analyse statistique");
        }
        updateActiveEvalStateBadge(eval.getState());

        loadDashboard(eval.getId());
        if (mainLayoutController != null) {
            mainLayoutController.setActiveEvaluation(eval);
            mainLayoutController.pushBackAction(this::returnToEvaluationsListDirectly);
        }
    }

    private void returnToEvaluationsListDirectly() {
        this.currentEvaluation = null;
        if (lblActiveEvalTitle != null) {
            lblActiveEvalTitle.setText("Correction & Résultats");
        }
        if (lblActiveEvalSubtitle != null) {
            lblActiveEvalSubtitle.setText("Tableau de bord de l'évaluation • Notes, copies corrigées et analyse statistique");
        }
        updateActiveEvalStateBadge(null);
        if (mainLayoutController != null) {
            mainLayoutController.clearActiveEvaluation();
        }
        clearDashboard();
        showSelectionView();
    }

    @FXML
    public void onBackToEvaluationsList() {
        if (mainLayoutController != null) {
            mainLayoutController.navigateBack();
        } else {
            returnToEvaluationsListDirectly();
        }
    }

    public void showSelectionView() {
        if (dashboardView != null) {
            dashboardView.setVisible(false);
            dashboardView.setManaged(false);
        }
        if (evalSelectionView != null) {
            evalSelectionView.setVisible(true);
            evalSelectionView.setManaged(true);
        }
        if (mainLayoutController != null) {
            mainLayoutController.clearActiveEvaluation();
        }
        if (currentGroup != null) {
            loadEvaluationsForGroup(currentGroup.getId());
        }
        if (evalCardsScroll != null && evalCardsScroll.isVisible()) {
            renderCards();
        }
    }

    public void showDashboardView() {
        if (evalSelectionView != null) {
            evalSelectionView.setVisible(false);
            evalSelectionView.setManaged(false);
        }
        if (dashboardView != null) {
            dashboardView.setVisible(true);
            dashboardView.setManaged(true);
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
            default -> {
                lblActiveEvalState.setText(state.name());
                lblActiveEvalState.setStyle("-fx-background-color: #e2e8f0; -fx-text-fill: #334155;");
            }
        }
    }

    public Evaluation getSelectedEvaluation() {
        return currentEvaluation;
    }

    private void updateCountLabel(int count) {
        if (lblEvalCount != null) {
            lblEvalCount.setText(count + " épreuve" + (count > 1 ? "s prêtes" : " prête"));
        }
    }

    public void setGroup(Group group) {
        this.currentGroup = group;
        if (group != null) {
            loadEvaluationsForGroup(group.getId());
        } else {
            printedEvaluationsList.clear();
            this.currentEvaluation = null;
            clearDashboard();
            updateCountLabel(0);
        }
        showSelectionView();
    }

    public void setCourse(Group course) { setGroup(course); }

    public Group getCurrentGroup() {
        return currentGroup;
    }

    public Group getCurrentCourse() { return getCurrentGroup(); }

    public void selectGroup(String groupId) {
        if (groupId == null) return;
        Group g = groupService.getGroup(groupId);
        if (g != null) {
            setGroup(g);
        }
    }

    public void selectCourse(String courseId) { selectGroup(courseId); }

    public void loadEvaluationsForGroup(String groupId) {
        if (groupId == null) {
            printedEvaluationsList.clear();
            this.currentEvaluation = null;
            clearDashboard();
            updateCountLabel(0);
            if (evalCardsFlowPane != null) evalCardsFlowPane.getChildren().clear();
            if (cardsEmptyStateBox != null) {
                cardsEmptyStateBox.setVisible(true);
                cardsEmptyStateBox.setManaged(true);
            }
            return;
        }
        var evals = evaluationService.getEvaluationsByGroup(groupId);
        var readyEvals = evals.stream()
                .filter(e -> e.getState() == EvaluationState.PRINTED || e.getState() == EvaluationState.ARCHIVED)
                .toList();

        printedEvaluationsList.setAll(readyEvals);
        updateCountLabel(readyEvals.size());
        if (evalCardsScroll != null && evalCardsScroll.isVisible()) {
            renderCards();
        }
    }

    public void loadEvaluationsForCourse(String courseId) { loadEvaluationsForGroup(courseId); }

    private void setScanFile(File file) {
        this.selectedScanFile = file;
        if (lblDropZone != null) {
            lblDropZone.setText("Fichier sélectionné : " + file.getName() + " (" + (file.length() / 1024) + " Ko)");
        }
        if (btnStartCorrection != null) {
            btnStartCorrection.setDisable(false);
        }
    }

    private javafx.stage.Window getWindow() {
        if (dashboardView != null && dashboardView.getScene() != null) {
            return dashboardView.getScene().getWindow();
        }
        if (evalSelectionView != null && evalSelectionView.getScene() != null) {
            return evalSelectionView.getScene().getWindow();
        }
        return null;
    }

    @FXML
    public void onBrowseFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Sélectionner les scans des copies d'examen");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Fichiers PDF ou Images", "*.pdf", "*.png", "*.jpg", "*.jpeg"));
        File file = chooser.showOpenDialog(getWindow());
        if (file != null) {
            setScanFile(file);
        }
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
        File file = chooser.showOpenDialog(getWindow());
        if (file == null) {
            return;
        }
        this.selectedScanFile = file;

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
            lblProgressStatus.setText("Initialisation de la reconnaissance optique de " + file.getName() + "...");
        }

        TaskProgressDialog progressDialog = new TaskProgressDialog(
                getWindow(),
                "Correction optique",
                "Reconnaissance optique des copies (" + file.getName() + ")",
                Feather.CHECK_CIRCLE
        );
        progressDialog.show();

        Task<ProcessingResult> task = new Task<>() {
            @Override
            protected ProcessingResult call() throws Exception {
                return documentProcessingService.processScanFile(
                        currentGroup.getId(),
                        eval.getId(),
                        selectedScanFile,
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

                evaluationService.getEvaluation(evaluationId);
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

    private void viewIndividualCopy(StudentGrade grade) {
        Evaluation eval = currentEvaluation;
        if (eval == null || grade == null || grade.assessmentId() == null) return;
        if (currentGroup == null) return;

        Platform.runLater(() -> {
            try {
                mainLayoutController.setStatus("Génération du visualiseur pour : " + grade.fullName());
                byte[] pdfBytes = documentService.generatePDFPaperAssessment(currentGroup.getId(), eval.getId(), grade.assessmentId());

                File tempPdf = File.createTempFile("copie_" + (grade.matriculation() != null ? grade.matriculation() : "etu") + "_", ".pdf");
                tempPdf.deleteOnExit();
                try (FileOutputStream fos = new FileOutputStream(tempPdf)) {
                    fos.write(pdfBytes);
                }

                String title = "Copie annotée : " + grade.fullName() + " (" + (grade.score() != null ? String.format("%.2f", grade.score()) : "-") + ")";
                mainLayoutController.openPdfViewer(tempPdf, title, () -> {
                    mainLayoutController.showCorrectionForEvaluation(currentGroup.getId(), eval.getId());
                });
            } catch (Exception e) {
                log.error("Échec de la consultation de la copie", e);
                notificationService.showError("Erreur", "Impossible de charger la copie corrigée : " + e.getMessage());
            }
        });
    }

    @FXML
    public void onExportExcel() {
        Evaluation eval = currentEvaluation;
        if (eval == null) return;
        if (currentGroup == null) return;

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
        if (eval == null) return;
        if (currentGroup == null) return;

        Platform.runLater(() -> {
            try {
                mainLayoutController.setStatus("Génération du PV de Notes...");
                byte[] pdfBytes = documentService.generatePDFCorrectionReport(currentGroup.getId(), eval.getId());

                File tempPdf = File.createTempFile("pv_notes_" + eval.getId() + "_", ".pdf");
                tempPdf.deleteOnExit();
                try (FileOutputStream fos = new FileOutputStream(tempPdf)) {
                    fos.write(pdfBytes);
                }

                mainLayoutController.openPdfViewer(tempPdf, "PV de Notes : " + eval.getDesignation(), () -> {
                    mainLayoutController.showCorrectionForEvaluation(currentGroup.getId(), eval.getId());
                });
            } catch (Exception e) {
                log.error("Échec de l'export du PV de notes", e);
                notificationService.showError("Erreur", "Impossible de générer le PV de notes : " + e.getMessage());
            }
        });
    }

    @FXML
    public void onViewAnnotatedPdf() {
        Evaluation eval = currentEvaluation;
        if (eval == null) return;
        if (currentGroup == null) return;

        Platform.runLater(() -> {
            try {
                mainLayoutController.setStatus("Génération du livret complet des copies...");
                byte[] pdfBytes = documentService.generatePDFPaperAssessments(currentGroup.getId(), eval.getId());

                File tempPdf = File.createTempFile("copies_toutes_" + eval.getId() + "_", ".pdf");
                tempPdf.deleteOnExit();
                try (FileOutputStream fos = new FileOutputStream(tempPdf)) {
                    fos.write(pdfBytes);
                }

                String title = "Toutes les copies annotées : " + eval.getDesignation();
                mainLayoutController.openPdfViewer(tempPdf, title, () -> {
                    mainLayoutController.showCorrectionForEvaluation(currentGroup.getId(), eval.getId());
                });
            } catch (Exception e) {
                log.error("Échec de l'affichage des copies corrigées", e);
                Platform.runLater(() -> notificationService.showError("Erreur", "Aucune copie corrigée disponible pour l'instant."));
            }
        });
    }

    @FXML
    public void onResetToConception() {
        if (currentEvaluation == null) return;
        resetEvaluationToConception(currentEvaluation);
        returnToEvaluationsListDirectly();
    }

    public void resetEvaluationToConception(Evaluation eval) {
        if (eval == null) return;

        String message = "Attention : cette action va repasser l'évaluation « " + eval.getDesignation() + " » en mode conception.\n\n"
                + "Toutes les données de production associées seront DÉFINITIVEMENT supprimées :\n"
                + "• Le document PDF des copies générées\n"
                + "• Les grilles de copies et codes-barres étudiants\n"
                + "• Les scans importés et les corrections optiques\n"
                + "• Toutes les notes et statistiques calculées\n\n"
                + "Les questions, réponses et paramètres de conception seront intégralement conservés.\n\n"
                + "Voulez-vous continuer ?";

        boolean confirmed = notificationService.confirm(
                "Réinitialiser la production",
                "Retourner en mode conception",
                message
        );

        if (!confirmed) return;

        try {
            evaluationService.resetToConception(eval.getId());
            notificationService.showSuccess(
                    "Mode conception restauré",
                    "L'évaluation a été réinitialisée en mode conception. Toutes les données de production ont été supprimées."
            );

            if (currentGroup != null) {
                loadEvaluationsForGroup(currentGroup.getId());
            }
        } catch (Exception e) {
            log.error("Erreur lors de la réinitialisation en mode conception de l'évaluation {}", eval.getId(), e);
            notificationService.showError("Erreur", "Impossible de réinitialiser l'évaluation : " + e.getMessage());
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
            mainLayoutController.openPdfViewer(pdf, "Sujet : " + eval.getDesignation(), () -> {
                if (currentEvaluation != null && currentEvaluation.getId().equals(eval.getId())) {
                    mainLayoutController.showCorrectionForEvaluation(groupId, eval.getId());
                } else {
                    mainLayoutController.showCorrectionForEvaluation(groupId, null);
                }
            });
        } else {
            notificationService.showWarning("Fichier introuvable", "Le sujet PDF n'a pas été trouvé pour cette évaluation.");
        }
    }

    public void selectGroupAndEvaluation(String groupId, String evaluationId) {
        if (groupId != null) {
            Group g = groupService.getGroup(groupId);
            if (g != null) {
                this.currentGroup = g;
                loadEvaluationsForGroup(g.getId());
            }
        }
        if (evaluationId != null) {
            Evaluation target = null;
            for (Evaluation e : printedEvaluationsList) {
                if (e.getId().equals(evaluationId)) {
                    target = e;
                    break;
                }
            }
            if (target == null) {
                target = evaluationService.getEvaluation(evaluationId);
            }
            if (target != null) {
                openEvaluationDashboard(target);
            } else {
                showSelectionView();
            }
        } else {
            showSelectionView();
        }
    }

    public void selectCourseAndEvaluation(String courseId, String evaluationId) {
        selectGroupAndEvaluation(courseId, evaluationId);
    }
}

package tk.tahri.eval.desktop.ui.controllers;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppPreferences;
import tk.tahri.eval.desktop.document.services.DocumentService;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.service.EvaluationService;
import tk.tahri.eval.desktop.service.GroupService;
import tk.tahri.eval.desktop.ui.NotificationService;

import java.io.File;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

public class EvaluationsViewController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(EvaluationsViewController.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final double TABLE_HEADER_HEIGHT = 38.0;
    private static final double TABLE_ROW_HEIGHT = 44.0;

    @FXML private Button btnNewEval;
    @FXML private TextField searchField;
    @FXML private Label lblEvalCount;

    @FXML private ToggleButton btnViewList;
    @FXML private ToggleButton btnViewGrid;

    // Section 1 : En cours de conception
    @FXML private Label lblConceptionCount;
    @FXML private HBox conceptionEmptyBox;
    @FXML private TableView<Evaluation> conceptionTable;
    @FXML private TableColumn<Evaluation, String> colConceptionDesignation;
    @FXML private TableColumn<Evaluation, String> colConceptionType;
    @FXML private TableColumn<Evaluation, String> colConceptionDate;
    @FXML private TableColumn<Evaluation, String> colConceptionQuestions;
    @FXML private TableColumn<Evaluation, String> colConceptionState;
    @FXML private TableColumn<Evaluation, Void> colConceptionActions;
    @FXML private FlowPane conceptionCardsFlowPane;

    // Section 2 : Examens imprimés & Correction
    @FXML private Label lblPrintedCount;
    @FXML private HBox printedEmptyBox;
    @FXML private TableView<Evaluation> printedTable;
    @FXML private TableColumn<Evaluation, String> colPrintedDesignation;
    @FXML private TableColumn<Evaluation, String> colPrintedType;
    @FXML private TableColumn<Evaluation, String> colPrintedDate;
    @FXML private TableColumn<Evaluation, String> colPrintedQuestions;
    @FXML private TableColumn<Evaluation, String> colPrintedState;
    @FXML private TableColumn<Evaluation, Void> colPrintedActions;
    @FXML private FlowPane printedCardsFlowPane;

    private final GroupService groupService;
    private final EvaluationService evaluationService;
    private final DocumentService documentService;
    private final NotificationService notificationService;
    private final AppPreferences appPreferences;
    private final MainLayoutController mainLayoutController;

    private final ObservableList<Evaluation> conceptionList = FXCollections.observableArrayList();
    private final ObservableList<Evaluation> printedList = FXCollections.observableArrayList();
    private FilteredList<Evaluation> filteredConceptionList;
    private FilteredList<Evaluation> filteredPrintedList;
    private AppPreferences.ViewMode currentViewMode = AppPreferences.ViewMode.LIST;
    private Group currentGroup;

    public EvaluationsViewController(GroupService groupService,
                                     EvaluationService evaluationService,
                                     DocumentService documentService,
                                     NotificationService notificationService,
                                     AppPreferences appPreferences,
                                     MainLayoutController mainLayoutController) {
        this.groupService = groupService;
        this.evaluationService = evaluationService;
        this.documentService = documentService;
        this.notificationService = notificationService;
        this.appPreferences = appPreferences;
        this.mainLayoutController = mainLayoutController;
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupConceptionTable();
        setupPrintedTable();
        setupIcons();
        setupListeners();
        setupViewToggle();
        if (mainLayoutController != null) {
            mainLayoutController.clearActiveEvaluation();
        }
    }

    private void setupViewToggle() {
        if (btnViewList == null || btnViewGrid == null) return;

        ToggleGroup viewGroup = new ToggleGroup();
        btnViewList.setToggleGroup(viewGroup);
        btnViewGrid.setToggleGroup(viewGroup);

        AppPreferences.ViewMode mode = appPreferences != null ? appPreferences.getEvaluationsViewMode() : AppPreferences.ViewMode.LIST;
        this.currentViewMode = mode;
        if (mode == AppPreferences.ViewMode.GRID) {
            btnViewGrid.setSelected(true);
        } else {
            btnViewList.setSelected(true);
        }
        refreshSectionsDisplay();

        viewGroup.selectedToggleProperty().addListener((_, oldVal, newVal) -> {
            if (newVal == null) {
                if (oldVal != null) {
                    oldVal.setSelected(true);
                }
                return;
            }
            AppPreferences.ViewMode selectedMode = newVal == btnViewGrid ? AppPreferences.ViewMode.GRID : AppPreferences.ViewMode.LIST;
            this.currentViewMode = selectedMode;
            refreshSectionsDisplay();
            if (appPreferences != null) {
                appPreferences.setEvaluationsViewMode(selectedMode);
            }
        });
    }

    private void refreshSectionsDisplay() {
        boolean isGrid = (currentViewMode == AppPreferences.ViewMode.GRID);
        List<Evaluation> conceptionItems = filteredConceptionList != null ? filteredConceptionList : conceptionList;
        List<Evaluation> printedItems = filteredPrintedList != null ? filteredPrintedList : printedList;

        updateSectionVisibility(conceptionItems, isGrid, conceptionEmptyBox, conceptionTable, conceptionCardsFlowPane, false);
        updateSectionVisibility(printedItems, isGrid, printedEmptyBox, printedTable, printedCardsFlowPane, true);

        updateCountLabels(conceptionItems.size(), printedItems.size());
    }

    private void updateSectionVisibility(List<Evaluation> items,
                                         boolean isGrid,
                                         HBox emptyBox,
                                         TableView<Evaluation> table,
                                         FlowPane cardsFlow,
                                         boolean isPrintedSection) {
        boolean isEmpty = items.isEmpty();

        if (emptyBox != null) {
            emptyBox.setVisible(isEmpty);
            emptyBox.setManaged(isEmpty);
        }

        boolean showTable = !isEmpty && !isGrid;
        if (table != null) {
            table.setVisible(showTable);
            table.setManaged(showTable);
            if (showTable) {
                double height = TABLE_HEADER_HEIGHT + (items.size() * TABLE_ROW_HEIGHT) + 4;
                table.setMinHeight(height);
                table.setPrefHeight(height);
                table.setMaxHeight(height);
            }
        }

        boolean showCards = !isEmpty && isGrid;
        if (cardsFlow != null) {
            cardsFlow.setVisible(showCards);
            cardsFlow.setManaged(showCards);
            cardsFlow.getChildren().clear();
            if (showCards) {
                for (Evaluation eval : items) {
                    cardsFlow.getChildren().add(createEvaluationCard(eval, isPrintedSection));
                }
            }
        }
    }

    private VBox createEvaluationCard(Evaluation eval, boolean isPrintedSection) {
        VBox card = new VBox(10);
        card.getStyleClass().add("eval-card");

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

        Label lblState = createStateBadge(eval.getState());
        lblState.getStyleClass().add("eval-card-badge");

        Label lblType = new Label(eval.getType() != null ? eval.getType() : Evaluation.TYPE_CONTROLE_CONTINU);
        lblType.setStyle("-fx-background-color: -color-bg-subtle; -fx-text-fill: -color-fg-muted; -fx-padding: 2 6; -fx-background-radius: 4px; -fx-font-size: 11px;");

        HBox badgesRow = new HBox(8, lblState, lblType);
        badgesRow.setAlignment(Pos.CENTER_LEFT);

        VBox detailsBox = new VBox(4);
        String dateStr = eval.getCreatedAt() != null ? eval.getCreatedAt().format(DATE_FORMATTER) : "-";
        int qCount = eval.getQuestions() != null ? eval.getQuestions().size() : 0;
        long durationMin = eval.getDuration() != null ? eval.getDuration().toMinutes() : 60;

        Label lblDate = new Label("Date : " + dateStr);
        lblDate.getStyleClass().add("eval-card-meta");

        Label lblQuestions = new Label(qCount + " question" + (qCount > 1 ? "s" : "") + " • Durée : " + durationMin + " min");
        lblQuestions.getStyleClass().add("eval-card-meta");

        Label lblOptions = new Label((eval.isDoubleSided() ? "Recto-Verso" : "Recto seul") + " • " + eval.getColumnCount() + " colonne" + (eval.getColumnCount() > 1 ? "s" : ""));
        lblOptions.getStyleClass().add("eval-card-meta");

        detailsBox.getChildren().addAll(lblDate, lblQuestions, lblOptions);

        VBox body = new VBox(10, lblTitle, badgesRow, detailsBox);
        VBox.setVgrow(body, Priority.ALWAYS);

        HBox footer = new HBox(8);
        footer.setAlignment(Pos.CENTER_RIGHT);
        footer.getStyleClass().add("eval-card-footer");

        if (isPrintedSection) {
            Button btnPdf = new Button();
            btnPdf.getStyleClass().add("card-action-btn");
            FontIcon pdfIcon = new FontIcon(Feather.FILE_TEXT);
            pdfIcon.setIconSize(14);
            btnPdf.setGraphic(pdfIcon);
            btnPdf.setTooltip(new Tooltip("Voir le PDF généré"));
            btnPdf.setOnAction(e -> {
                e.consume();
                openPdfForEvaluation(eval);
            });
            footer.getChildren().add(btnPdf);
        }

        Button btnMenu = new Button();
        btnMenu.getStyleClass().add("card-action-btn");
        FontIcon kebabIcon = new FontIcon(Feather.MORE_VERTICAL);
        kebabIcon.setIconSize(15);
        btnMenu.setGraphic(kebabIcon);
        btnMenu.setTooltip(new Tooltip("Actions de l'évaluation"));

        ContextMenu menu = buildContextMenu(eval, isPrintedSection);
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
        card.setOnMouseClicked(_ -> openEvaluation(eval));

        return card;
    }

    private ContextMenu buildContextMenu(Evaluation eval, boolean isPrintedSection) {
        ContextMenu menu = new ContextMenu();

        if (!isPrintedSection) {
            MenuItem itemEdit = new MenuItem("Concevoir / Éditer les questions");
            FontIcon editIcon = new FontIcon(Feather.EDIT_3);
            editIcon.setIconSize(13);
            itemEdit.setGraphic(editIcon);
            itemEdit.setOnAction(ev -> {
                ev.consume();
                openBuilder(eval);
            });
            menu.getItems().add(itemEdit);
        } else {
            MenuItem itemDashboard = new MenuItem("Tableau de bord & Correction");
            FontIcon dashIcon = new FontIcon(Feather.CHECK_CIRCLE);
            dashIcon.setIconSize(13);
            itemDashboard.setGraphic(dashIcon);
            itemDashboard.setOnAction(ev -> {
                ev.consume();
                openCorrectionDashboard(eval);
            });

            MenuItem itemPdf = new MenuItem("Voir le PDF généré");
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
                openBuilder(eval);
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

            menu.getItems().addAll(itemDashboard, itemPdf, itemView, new SeparatorMenuItem(), itemReset);
        }

        MenuItem itemDelete = new MenuItem("Supprimer l'évaluation");
        FontIcon trashIcon = new FontIcon(Feather.TRASH_2);
        trashIcon.setIconColor(javafx.scene.paint.Color.web("#ba1a1a"));
        trashIcon.setIconSize(13);
        itemDelete.setGraphic(trashIcon);
        itemDelete.setOnAction(ev -> {
            ev.consume();
            deleteEvaluation(eval);
        });
        menu.getItems().add(itemDelete);

        return menu;
    }

    private void setupConceptionTable() {
        configureCommonColumns(
                colConceptionDesignation,
                colConceptionType,
                colConceptionDate,
                colConceptionQuestions,
                colConceptionState
        );

        colConceptionActions.setCellFactory(_ -> new TableCell<>() {
            private final Button btnEdit = new Button("Éditer");
            private final Button btnMenu = new Button();
            private final HBox pane = new HBox(6, btnEdit, btnMenu);

            {
                pane.setAlignment(Pos.CENTER);

                btnEdit.getStyleClass().add("card-action-btn");
                btnEdit.setStyle("-fx-text-fill: #004faa; -fx-font-weight: 600;");
                FontIcon editIcon = new FontIcon(Feather.EDIT_3);
                editIcon.setIconSize(13);
                btnEdit.setGraphic(editIcon);
                btnEdit.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableRow() != null ? getTableRow().getItem() : null;
                    if (eval != null) {
                        openBuilder(eval);
                    }
                });

                btnMenu.getStyleClass().add("card-action-btn");
                FontIcon kebabIcon = new FontIcon(Feather.MORE_VERTICAL);
                kebabIcon.setIconSize(15);
                btnMenu.setGraphic(kebabIcon);
                btnMenu.setTooltip(new Tooltip("Actions de l'évaluation"));
                btnMenu.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableRow() != null ? getTableRow().getItem() : null;
                    if (eval != null) {
                        buildContextMenu(eval, false).show(btnMenu, Side.BOTTOM, 0, 0);
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(null);
                    setGraphic(pane);
                }
            }
        });

        conceptionTable.setRowFactory(_ -> {
            TableRow<Evaluation> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    openBuilder(row.getItem());
                }
            });
            return row;
        });

        filteredConceptionList = new FilteredList<>(conceptionList, _ -> true);
        SortedList<Evaluation> sortedConception = new SortedList<>(filteredConceptionList);
        sortedConception.comparatorProperty().bind(conceptionTable.comparatorProperty());
        conceptionTable.setItems(sortedConception);
    }

    private void setupPrintedTable() {
        configureCommonColumns(
                colPrintedDesignation,
                colPrintedType,
                colPrintedDate,
                colPrintedQuestions,
                colPrintedState
        );

        colPrintedActions.setCellFactory(_ -> new TableCell<>() {
            private final Button btnPdf = new Button();
            private final Button btnOpen = new Button("Corriger");
            private final Button btnMenu = new Button();
            private final HBox pane = new HBox(6, btnPdf, btnOpen, btnMenu);

            {
                pane.setAlignment(Pos.CENTER);

                btnPdf.getStyleClass().add("card-action-btn");
                FontIcon pdfIcon = new FontIcon(Feather.FILE_TEXT);
                pdfIcon.setIconSize(14);
                btnPdf.setGraphic(pdfIcon);
                btnPdf.setTooltip(new Tooltip("Voir le PDF généré"));
                btnPdf.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableRow() != null ? getTableRow().getItem() : null;
                    if (eval != null) {
                        openPdfForEvaluation(eval);
                    }
                });

                btnOpen.getStyleClass().add("card-action-btn");
                btnOpen.setStyle("-fx-text-fill: #004faa; -fx-font-weight: 600;");
                FontIcon arrowIcon = new FontIcon(Feather.ARROW_RIGHT);
                arrowIcon.setIconSize(13);
                btnOpen.setGraphic(arrowIcon);
                btnOpen.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableRow() != null ? getTableRow().getItem() : null;
                    if (eval != null) {
                        openCorrectionDashboard(eval);
                    }
                });

                btnMenu.getStyleClass().add("card-action-btn");
                FontIcon kebabIcon = new FontIcon(Feather.MORE_VERTICAL);
                kebabIcon.setIconSize(15);
                btnMenu.setGraphic(kebabIcon);
                btnMenu.setTooltip(new Tooltip("Actions de l'évaluation"));
                btnMenu.setOnAction(e -> {
                    e.consume();
                    Evaluation eval = getTableRow() != null ? getTableRow().getItem() : null;
                    if (eval != null) {
                        buildContextMenu(eval, true).show(btnMenu, Side.BOTTOM, 0, 0);
                    }
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(null);
                    setGraphic(pane);
                }
            }
        });

        printedTable.setRowFactory(_ -> {
            TableRow<Evaluation> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    openCorrectionDashboard(row.getItem());
                }
            });
            return row;
        });

        filteredPrintedList = new FilteredList<>(printedList, _ -> true);
        SortedList<Evaluation> sortedPrinted = new SortedList<>(filteredPrintedList);
        sortedPrinted.comparatorProperty().bind(printedTable.comparatorProperty());
        printedTable.setItems(sortedPrinted);
    }

    private void configureCommonColumns(TableColumn<Evaluation, String> colDesignation,
                                        TableColumn<Evaluation, String> colType,
                                        TableColumn<Evaluation, String> colDate,
                                        TableColumn<Evaluation, String> colQuestions,
                                        TableColumn<Evaluation, String> colState) {
        colDesignation.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue() != null && c.getValue().getDesignation() != null ? c.getValue().getDesignation() : "Sans nom"
        ));
        colDesignation.setCellFactory(_ -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setStyle("");
                } else {
                    setText(item);
                    setGraphic(null);
                    setStyle("-fx-font-weight: 600; -fx-text-fill: -color-fg-default;");
                }
            }
        });

        colType.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue() != null && c.getValue().getType() != null ? c.getValue().getType() : Evaluation.TYPE_CONTROLE_CONTINU
        ));
        colType.setCellFactory(_ -> new TableCell<>() {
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

        colDate.setCellValueFactory(c -> {
            if (c.getValue() != null && c.getValue().getCreatedAt() != null) {
                return new SimpleStringProperty(c.getValue().getCreatedAt().format(DATE_FORMATTER));
            }
            return new SimpleStringProperty("-");
        });

        colQuestions.setCellValueFactory(c -> {
            int qCount = (c.getValue() != null && c.getValue().getQuestions() != null)
                    ? c.getValue().getQuestions().size() : 0;
            return new SimpleStringProperty(qCount + " question" + (qCount > 1 ? "s" : ""));
        });

        colState.setCellValueFactory(c -> {
            EvaluationState st = (c.getValue() != null && c.getValue().getState() != null)
                    ? c.getValue().getState() : EvaluationState.CONCEPTION;
            return new SimpleStringProperty(st.name());
        });
        colState.setCellFactory(_ -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    EvaluationState state;
                    try {
                        state = EvaluationState.valueOf(item);
                    } catch (IllegalArgumentException _) {
                        state = EvaluationState.CONCEPTION;
                    }
                    setGraphic(createStateBadge(state));
                    setText(null);
                }
            }
        });
    }

    private Label createStateBadge(EvaluationState state) {
        Label badge = new Label();
        badge.getStyleClass().add("tag-badge");
        switch (state) {
            case PRINTED -> {
                badge.setText("Prêt pour impression");
                badge.setStyle("-fx-background-color: #fef3c7; -fx-text-fill: #92400e;");
            }
            case ARCHIVED -> {
                badge.setText("Copies scannées / Noté");
                badge.setStyle("-fx-background-color: #d1fae5; -fx-text-fill: #065f46;");
            }
            case null, default -> {
                badge.setText("Brouillon / Conception");
                badge.setStyle("-fx-background-color: #fef7e0; -fx-text-fill: #b06000;");
            }
        }
        return badge;
    }

    private void setupIcons() {
        if (btnNewEval != null) btnNewEval.setGraphic(new FontIcon(Feather.PLUS));
    }

    private void setupListeners() {
        if (searchField != null) {
            searchField.textProperty().addListener((_, _, newVal) -> filterEvaluations(newVal));
        }

        if (conceptionTable != null) {
            conceptionTable.getSelectionModel().selectedItemProperty().addListener((_, _, newVal) -> {
                if (newVal != null) {
                    if (printedTable != null) printedTable.getSelectionModel().clearSelection();
                    if (mainLayoutController != null) mainLayoutController.setActiveEvaluation(newVal);
                } else if (printedTable == null || printedTable.getSelectionModel().getSelectedItem() == null) {
                    if (mainLayoutController != null) mainLayoutController.clearActiveEvaluation();
                }
            });
        }

        if (printedTable != null) {
            printedTable.getSelectionModel().selectedItemProperty().addListener((_, _, newVal) -> {
                if (newVal != null) {
                    if (conceptionTable != null) conceptionTable.getSelectionModel().clearSelection();
                    if (mainLayoutController != null) mainLayoutController.setActiveEvaluation(newVal);
                } else if (conceptionTable == null || conceptionTable.getSelectionModel().getSelectedItem() == null) {
                    if (mainLayoutController != null) mainLayoutController.clearActiveEvaluation();
                }
            });
        }
    }

    private void filterEvaluations(String query) {
        String lower = (query == null || query.isBlank()) ? "" : query.trim().toLowerCase();
        java.util.function.Predicate<Evaluation> predicate = e -> {
            if (lower.isEmpty()) return true;
            String desig = e.getDesignation() != null ? e.getDesignation().toLowerCase() : "";
            String type = e.getType() != null ? e.getType().toLowerCase() : "";
            return desig.contains(lower) || type.contains(lower);
        };

        if (filteredConceptionList != null) filteredConceptionList.setPredicate(predicate);
        if (filteredPrintedList != null) filteredPrintedList.setPredicate(predicate);

        refreshSectionsDisplay();
    }

    private void updateCountLabels(int conceptionCount, int printedCount) {
        int total = conceptionCount + printedCount;
        if (lblEvalCount != null) {
            lblEvalCount.setText(total + " évaluation" + (total > 1 ? "s" : ""));
        }
        if (lblConceptionCount != null) {
            lblConceptionCount.setText(String.valueOf(conceptionCount));
        }
        if (lblPrintedCount != null) {
            lblPrintedCount.setText(String.valueOf(printedCount));
        }
    }

    private void openEvaluation(Evaluation eval) {
        if (eval == null) return;
        if (eval.getState() == EvaluationState.CONCEPTION || eval.getState() == null) {
            openBuilder(eval);
        } else {
            openCorrectionDashboard(eval);
        }
    }

    private void openBuilder(Evaluation eval) {
        if (eval != null && mainLayoutController != null) {
            mainLayoutController.openEvaluationBuilder(eval.getId());
        }
    }

    private void openCorrectionDashboard(Evaluation eval) {
        if (eval != null && mainLayoutController != null) {
            String groupId = currentGroup != null ? currentGroup.getId() : eval.groupId();
            mainLayoutController.showCorrectionForEvaluation(groupId, eval.getId());
        }
    }

    private void openPdfForEvaluation(Evaluation eval) {
        if (eval == null || documentService == null || mainLayoutController == null) return;
        File pdf = documentService.getGeneratedPdfFile(eval.getId());
        if (pdf != null && pdf.exists()) {
            String groupId = currentGroup != null ? currentGroup.getId() : eval.groupId();
            mainLayoutController.openPdfViewer(pdf, "Sujet : " + eval.getDesignation(),
                    () -> mainLayoutController.showEvaluationsForGroup(groupId));
        } else {
            notificationService.showWarning("Fichier introuvable", "Le sujet PDF n'a pas été trouvé pour cette évaluation.");
        }
    }

    public void setGroup(Group group) {
        this.currentGroup = group;
        if (mainLayoutController != null) {
            mainLayoutController.clearActiveEvaluation();
        }
        if (group != null) {
            loadEvaluations(group.getId());
        } else {
            clearTablesAndLists();
        }
    }

    private void clearTablesAndLists() {
        if (conceptionTable != null) conceptionTable.getSelectionModel().clearSelection();
        if (printedTable != null) printedTable.getSelectionModel().clearSelection();
        conceptionList.clear();
        printedList.clear();
        refreshSectionsDisplay();
    }

    public void loadEvaluations(String groupId) {
        if (conceptionTable != null) conceptionTable.getSelectionModel().clearSelection();
        if (printedTable != null) printedTable.getSelectionModel().clearSelection();

        if (groupId == null) {
            clearTablesAndLists();
            return;
        }

        List<Evaluation> allEvals = evaluationService.getEvaluationsByGroup(groupId);
        List<Evaluation> inConception = allEvals.stream()
                .filter(e -> e.getState() == null || e.getState() == EvaluationState.CONCEPTION)
                .toList();
        List<Evaluation> printedOrArchived = allEvals.stream()
                .filter(e -> e.getState() == EvaluationState.PRINTED || e.getState() == EvaluationState.ARCHIVED)
                .toList();

        conceptionList.setAll(inConception);
        printedList.setAll(printedOrArchived);
        filterEvaluations(searchField != null ? searchField.getText() : null);
    }

    @FXML
    public void onNewEvaluation() {
        if (currentGroup == null) {
            notificationService.showWarning("Sélection requise", "Veuillez d'abord sélectionner un groupe.");
            return;
        }

        Dialog<Evaluation> dialog = new Dialog<>();
        dialog.setTitle("Nouvelle Évaluation");
        dialog.setHeaderText("Création d'une évaluation pour " + currentGroup.getName());

        ButtonType btnCreateType = new ButtonType("Créer", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(btnCreateType, ButtonType.CANCEL);

        javafx.scene.layout.GridPane grid = new javafx.scene.layout.GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new javafx.geometry.Insets(16));

        TextField txtName = new TextField("Contrôle Continu 1");
        txtName.setPromptText("Ex : Contrôle Continu 1 ou Examen Final");
        txtName.setPrefWidth(300);

        ComboBox<String> comboType = new ComboBox<>();
        comboType.getItems().addAll(Evaluation.TYPE_CONTROLE_CONTINU, Evaluation.TYPE_FIN_MODULE);
        comboType.setValue(Evaluation.TYPE_CONTROLE_CONTINU);
        comboType.setMaxWidth(Double.MAX_VALUE);

        grid.add(new Label("Intitulé de l'évaluation * :"), 0, 0);
        grid.add(txtName, 1, 0);
        grid.add(new Label("Type d'évaluation * :"), 0, 1);
        grid.add(comboType, 1, 1);

        dialog.getDialogPane().setContent(grid);

        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == btnCreateType && !txtName.getText().isBlank()) {
                return evaluationService.createEvaluation(currentGroup.getId(), txtName.getText().trim(), comboType.getValue());
            }
            return null;
        });

        Optional<Evaluation> result = dialog.showAndWait();
        result.ifPresent(created -> {
            loadEvaluations(currentGroup.getId());
            mainLayoutController.openEvaluationBuilder(created.getId());
        });
    }

    public void deleteEvaluation(Evaluation selected) {
        if (selected == null) return;

        String groupId = selected.groupId() != null ? selected.groupId()
                : (currentGroup != null ? currentGroup.getId() : null);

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
            return;
        }

        try {
            evaluationService.deleteEvaluation(selected.getId());
            if (groupId != null) {
                loadEvaluations(groupId);
            }
            notificationService.showSuccess("Évaluation supprimée", "L'évaluation « " + selected.getDesignation() + " » a été supprimée avec succès.");
        } catch (Exception e) {
            log.error("Échec de la suppression de l'évaluation", e);
            notificationService.showError("Erreur", "Impossible de supprimer l'évaluation : " + e.getMessage());
        }
    }

    public void resetEvaluationToConception(Evaluation selected) {
        if (selected == null) return;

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
            return;
        }

        try {
            evaluationService.resetToConception(selected.getId());
            String groupId = selected.groupId() != null ? selected.groupId()
                    : (currentGroup != null ? currentGroup.getId() : null);
            if (groupId != null) {
                loadEvaluations(groupId);
            }
            notificationService.showSuccess(
                    "Mode conception restauré",
                    "L'évaluation a été réinitialisée en mode conception. Vous pouvez désormais modifier les questions et barèmes."
            );
        } catch (Exception e) {
            log.error("Échec de la réinitialisation en mode conception", e);
            notificationService.showError("Erreur", "Impossible de réinitialiser l'évaluation : " + e.getMessage());
        }
    }
}

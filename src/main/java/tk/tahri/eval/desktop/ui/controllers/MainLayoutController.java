package tk.tahri.eval.desktop.ui.controllers;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Separator;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;
import javafx.util.Duration;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppContext;
import tk.tahri.eval.desktop.config.AppVersion;
import tk.tahri.eval.desktop.document.services.DocumentService;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.service.EvaluationService;
import tk.tahri.eval.desktop.service.GroupService;
import tk.tahri.eval.desktop.service.ImageStorageService;
import tk.tahri.eval.desktop.ui.NotificationService;
import tk.tahri.eval.desktop.ui.util.EvaluationDialogHelper;
import tk.tahri.eval.desktop.ui.util.GroupDialogHelper;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;

public class MainLayoutController implements Initializable, NotificationService.ToastPresenter {

    private static final Logger log = LoggerFactory.getLogger(MainLayoutController.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private enum RightPaneMode {
        WELCOME,
        STUDENTS,
        BUILDER,
        CORRECTION,
        PDF_VIEWER,
        SETTINGS
    }

    // Colonne 1 : Rail des groupes
    @FXML private VBox groupRail;
    @FXML private Button btnToggleEvalColumn;
    @FXML private VBox groupTilesContainer;
    @FXML private Button btnAddGroup;
    @FXML private Button btnSettings;

    // Colonne 2 : Liste Étudiants & Évaluations
    @FXML private VBox evalListColumn;
    @FXML private Button btnNewEvaluation;
    @FXML private Label lblActiveGroupName;
    @FXML private Button btnToggleSearch;
    @FXML private Button btnGroupMenu;
    @FXML private HBox evalSearchBox;
    @FXML private TextField evalSearchField;
    @FXML private Button btnClearSearch;
    @FXML private VBox studentsNavWrapper;
    @FXML private HBox studentsNavItem;
    @FXML private Label lblStudentsCount;
    @FXML private VBox conceptionSectionBox;
    @FXML private Label lblConceptionCount;
    @FXML private VBox conceptionItemsBox;
    @FXML private Separator evalSectionsSeparator;
    @FXML private VBox printedSectionBox;
    @FXML private Label lblPrintedCount;
    @FXML private VBox printedItemsBox;
    @FXML private VBox evalListEmptyBox;
    @FXML private Label lblEvalListEmpty;
    @FXML private Button btnEmptyCreateEval;
    @FXML private Label lblEvalFooterCount;

    // Colonne 3 : Espace principal
    @FXML private VBox workspaceContainer;
    @FXML private HBox workspaceHeader;
    @FXML private Button btnExpandSidebar;
    @FXML private Button btnWorkspaceBack;
    @FXML private Label lblWorkspaceTitle;
    @FXML private Label lblWorkspaceSubtitle;
    @FXML private Label lblWorkspaceStateBadge;
    @FXML private HBox workspaceActionsBox;
    @FXML private StackPane contentArea;
    @FXML private Label statusLabel;

    private final AppContext applicationContext;
    private final GroupService groupService;
    private final EvaluationService evaluationService;
    private final DocumentService documentService;
    private final ImageStorageService imageStorageService;
    private final NotificationService notificationService;

    private final Deque<Runnable> overlayBackStack = new ArrayDeque<>();
    private boolean isNavigatingBack = false;
    private boolean evalColumnVisible = true;

    private List<Group> allGroups = new ArrayList<>();
    private List<Evaluation> activeGroupEvaluations = new ArrayList<>();
    private Group activeGroup;
    private Evaluation activeEvaluation;
    private RightPaneMode currentMode = RightPaneMode.WELCOME;

    private Node studentsViewNode;
    private StudentsViewController studentsViewController;
    private VBox toastContainer;

    public MainLayoutController(AppContext applicationContext,
                                GroupService groupService,
                                EvaluationService evaluationService,
                                DocumentService documentService,
                                ImageStorageService imageStorageService,
                                NotificationService notificationService) {
        this.applicationContext = applicationContext;
        this.groupService = groupService;
        this.evaluationService = evaluationService;
        this.documentService = documentService;
        this.imageStorageService = imageStorageService;
        this.notificationService = notificationService;
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        if (notificationService != null) {
            notificationService.setToastPresenter(this);
        }
        setupSearchListener();
        setupShortcutsListener();
        loadInitialData();
    }

    private void setupSearchListener() {
        if (evalSearchField != null) {
            evalSearchField.textProperty().addListener((_, _, _) -> renderEvaluationsList());
        }
    }

    private void loadInitialData() {
        allGroups = groupService.getAllGroups();
        if (allGroups.isEmpty()) {
            activeGroup = null;
            activeEvaluation = null;
            activeGroupEvaluations = new ArrayList<>();
            renderGroupRail();
            renderEvaluationsSidebar();
            showWelcomePane();
        } else {
            selectGroup(allGroups.getFirst());
        }
    }

    // =========================================================================
    // RAFRAÎCHISSEMENT & SÉLECTION DES 3 COLONNES
    // =========================================================================

    public void refreshAll() {
        allGroups = groupService.getAllGroups();
        if (allGroups.isEmpty()) {
            activeGroup = null;
            activeEvaluation = null;
            activeGroupEvaluations = new ArrayList<>();
            renderGroupRail();
            renderEvaluationsSidebar();
            showWelcomePane();
            return;
        }
        String currentId = activeGroup != null ? activeGroup.getId() : null;
        Group matching = allGroups.stream()
                .filter(g -> g.getId().equals(currentId))
                .findFirst()
                .orElse(allGroups.getFirst());
        selectGroup(matching);
    }

    public void refreshSidebar() {
        allGroups = groupService.getAllGroups();
        if (activeGroup != null) {
            String activeId = activeGroup.getId();
            activeGroup = allGroups.stream()
                    .filter(g -> g.getId().equals(activeId))
                    .findFirst()
                    .orElse(allGroups.isEmpty() ? null : allGroups.getFirst());
        }
        if (activeGroup != null) {
            activeGroupEvaluations = evaluationService.getEvaluationsByGroup(activeGroup.getId());
            if (activeEvaluation != null) {
                String evalId = activeEvaluation.getId();
                activeEvaluation = activeGroupEvaluations.stream()
                        .filter(e -> e.getId().equals(evalId))
                        .findFirst()
                        .orElse(null);
            }
        } else {
            activeGroupEvaluations = new ArrayList<>();
            activeEvaluation = null;
        }
        renderGroupRail();
        renderEvaluationsSidebar();
    }

    public void refreshStudentsCount(String groupId) {
        if (activeGroup != null && activeGroup.getId().equals(groupId) && lblStudentsCount != null) {
            int count = groupService.getStudents(groupId).size();
            lblStudentsCount.setText(String.valueOf(count));
        }
    }

    public void selectGroup(Group group) {
        if (group == null) {
            activeGroup = null;
            activeEvaluation = null;
            activeGroupEvaluations = new ArrayList<>();
            renderGroupRail();
            renderEvaluationsSidebar();
            showWelcomePane();
            return;
        }

        clearOverlayStack();
        this.activeGroup = group;
        this.activeEvaluation = null;
        this.allGroups = groupService.getAllGroups();
        this.activeGroupEvaluations = evaluationService.getEvaluationsByGroup(group.getId());

        if (evalSearchField != null && !evalSearchField.getText().isEmpty()) {
            evalSearchField.clear();
        }

        renderGroupRail();
        renderEvaluationsSidebar();

        // Règle validée : ouvre la 1re évaluation s'il en existe, sinon ouvre Étudiants
        if (!activeGroupEvaluations.isEmpty()) {
            selectEvaluation(activeGroupEvaluations.getFirst());
        } else {
            selectStudents();
        }
    }

    public void selectEvaluation(Evaluation evaluation) {
        if (evaluation == null) {
            selectStudents();
            return;
        }

        // Assurer que le groupe parent est actif
        if (activeGroup == null || !activeGroup.getId().equals(evaluation.getGroupId())) {
            Group parent = resolveGroup(evaluation.getGroupId());
            if (parent != null) {
                this.activeGroup = parent;
                this.allGroups = groupService.getAllGroups();
                this.activeGroupEvaluations = evaluationService.getEvaluationsByGroup(parent.getId());
            }
        }

        clearOverlayStack();
        this.activeEvaluation = evaluation;
        updateSettingsButtonActive(false);

        EvaluationState state = evaluation.getState() != null ? evaluation.getState() : EvaluationState.CONCEPTION;
        if (state == EvaluationState.CONCEPTION) {
            openEvaluationBuilderInternal(evaluation);
        } else {
            openCorrectionDashboardInternal(activeGroup, evaluation);
        }

        renderGroupRail();
        renderEvaluationsSidebar();
    }

    public void onEvaluationStateChanged(String evaluationId) {
        refreshSidebar();
        if (evaluationId == null || evaluationId.isBlank()) return;
        try {
            Evaluation fresh = evaluationService.getEvaluation(evaluationId);
            if (fresh != null) {
                selectEvaluation(fresh);
            }
        } catch (Exception e) {
            log.warn("Impossible de recharger l'évaluation après changement d'état : {}", evaluationId, e);
        }
    }

    @FXML
    public void onStudentsNavClicked() {
        selectStudents();
    }

    public void selectStudents() {
        if (activeGroup == null) {
            showWelcomePane();
            return;
        }
        clearOverlayStack();
        this.activeEvaluation = null;
        this.currentMode = RightPaneMode.STUDENTS;
        updateSettingsButtonActive(false);

        try {
            if (studentsViewNode == null || studentsViewController == null) {
                FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/students-view.fxml"));
                loader.setControllerFactory(applicationContext::getBean);
                studentsViewNode = loader.load();
                studentsViewController = loader.getController();
            }
            studentsViewController.setGroup(activeGroup);
            setContentNode(studentsViewNode);
            updateWorkspaceHeader(
                    "Étudiants & Inscriptions",
                    formatGroupSubtitle(activeGroup),
                    null,
                    null,
                    false
            );
            setWorkspaceActions(studentsViewController.getHeaderActions());
            setStatus("Groupe actif : " + activeGroup.getName());
        } catch (IOException e) {
            log.error("Échec du chargement de la vue Étudiants", e);
        }

        renderGroupRail();
        renderEvaluationsSidebar();
    }

    // =========================================================================
    // RENDU COLONNE 1 : RAIL DES GROUPES
    // =========================================================================

    private void renderGroupRail() {
        if (groupTilesContainer == null) return;
        groupTilesContainer.getChildren().clear();

        for (Group group : allGroups) {
            VBox tile = buildGroupRailTile(group);
            groupTilesContainer.getChildren().add(tile);
        }
    }

    private VBox buildGroupRailTile(Group group) {
        boolean isActive = activeGroup != null && activeGroup.getId().equals(group.getId()) && currentMode != RightPaneMode.SETTINGS;

        VBox tile = new VBox(4);
        tile.getStyleClass().add("group-rail-tile");
        if (isActive) {
            tile.getStyleClass().add("group-rail-tile-active");
        }

        String themeColor = (group.getTheme() != null && !group.getTheme().isBlank())
                ? group.getTheme()
                : GroupDialogHelper.DEFAULT_THEME;

        StackPane avatar = new StackPane();
        avatar.getStyleClass().add("group-rail-avatar");
        avatar.setStyle("-fx-background-color: " + themeColor + ";");

        File logoFile = GroupDialogHelper.resolveLogoFile(group.getLogoUrl(), imageStorageService);
        if (logoFile != null && logoFile.exists()) {
            try {
                Image img = new Image(logoFile.toURI().toString(), 36, 36, true, true);
                ImageView iv = new ImageView(img);
                iv.setFitWidth(36);
                iv.setFitHeight(36);
                Rectangle clip = new Rectangle(36, 36);
                clip.setArcWidth(14);
                clip.setArcHeight(14);
                iv.setClip(clip);
                avatar.getChildren().add(iv);
            } catch (Exception _) {
                avatar.getChildren().add(createInitialsLabel(group.getName()));
            }
        } else {
            avatar.getChildren().add(createInitialsLabel(group.getName()));
        }

        Label lblName = new Label(group.getName() != null ? group.getName() : "Groupe");
        lblName.getStyleClass().add("group-rail-label");

        tile.getChildren().addAll(avatar, lblName);

        StringBuilder tip = new StringBuilder(group.getName() != null ? group.getName() : "Groupe");
        String sub = formatGroupSubtitle(group);
        if (!sub.isBlank()) tip.append("\n").append(sub);
        if (group.getEtablissement() != null && !group.getEtablissement().isBlank()) {
            tip.append("\n").append(group.getEtablissement());
        }
        Tooltip.install(tile, new Tooltip(tip.toString()));

        ContextMenu ctx = buildGroupContextMenu(group);
        tile.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                selectGroup(group);
            } else if (event.getButton() == MouseButton.SECONDARY) {
                ctx.show(tile, event.getScreenX(), event.getScreenY());
            }
        });

        return tile;
    }

    private Label createInitialsLabel(String name) {
        String initials = "G";
        if (name != null && !name.isBlank()) {
            String[] parts = name.trim().split("\\s+");
            if (parts.length >= 2) {
                initials = (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
            } else {
                initials = name.trim().substring(0, Math.min(2, name.trim().length())).toUpperCase();
            }
        }
        Label lbl = new Label(initials);
        lbl.getStyleClass().add("group-rail-avatar-letter");
        return lbl;
    }

    private ContextMenu buildGroupContextMenu(Group group) {
        ContextMenu menu = new ContextMenu();
        MenuItem itemEdit = new MenuItem("Modifier le groupe");
        itemEdit.setGraphic(new FontIcon(Feather.EDIT_2));
        itemEdit.setOnAction(_ -> editGroup(group));

        MenuItem itemDelete = new MenuItem("Supprimer le groupe");
        itemDelete.setGraphic(new FontIcon(Feather.TRASH_2));
        itemDelete.setOnAction(_ -> deleteGroup(group));

        menu.getItems().addAll(itemEdit, new SeparatorMenuItem(), itemDelete);
        return menu;
    }

    // =========================================================================
    // RENDU COLONNE 2 : ÉTUDIANTS & ÉVALUATIONS (2 SECTIONS)
    // =========================================================================

    private void renderEvaluationsSidebar() {
        boolean hasGroup = activeGroup != null;

        if (lblActiveGroupName != null) {
            lblActiveGroupName.setText(hasGroup ? activeGroup.getName() : "Aucun groupe");
            if (hasGroup) {
                String sub = formatGroupSubtitle(activeGroup);
                lblActiveGroupName.setTooltip(new Tooltip(activeGroup.getName() + (sub.isBlank() ? "" : " • " + sub)));
            } else {
                lblActiveGroupName.setTooltip(null);
            }
        }
        if (btnNewEvaluation != null) btnNewEvaluation.setDisable(!hasGroup);
        if (btnGroupMenu != null) btnGroupMenu.setDisable(!hasGroup);
        if (btnToggleSearch != null) btnToggleSearch.setDisable(!hasGroup);
        if (studentsNavWrapper != null) {
            studentsNavWrapper.setVisible(hasGroup);
            studentsNavWrapper.setManaged(hasGroup);
        }

        if (hasGroup) {
            refreshStudentsCount(activeGroup.getId());
            if (studentsNavItem != null) {
                studentsNavItem.getStyleClass().remove("sidebar-students-item-active");
                if (currentMode == RightPaneMode.STUDENTS) {
                    studentsNavItem.getStyleClass().add("sidebar-students-item-active");
                }
            }
        }

        renderEvaluationsList();
    }

    private void renderEvaluationsList() {
        if (conceptionItemsBox == null || printedItemsBox == null) return;
        conceptionItemsBox.getChildren().clear();
        printedItemsBox.getChildren().clear();

        if (activeGroup == null) {
            setVisibleManaged(conceptionSectionBox, false);
            setVisibleManaged(evalSectionsSeparator, false);
            setVisibleManaged(printedSectionBox, false);
            setVisibleManaged(evalListEmptyBox, true);
            if (lblEvalListEmpty != null) lblEvalListEmpty.setText("Créez un groupe pour commencer");
            if (btnEmptyCreateEval != null) {
                btnEmptyCreateEval.setText("Nouveau groupe");
                btnEmptyCreateEval.setOnAction(_ -> onNewGroup());
            }
            if (lblEvalFooterCount != null) lblEvalFooterCount.setText("0 évaluation");
            return;
        }

        String query = (evalSearchField != null && evalSearchField.getText() != null)
                ? evalSearchField.getText().trim().toLowerCase()
                : "";

        List<Evaluation> filtered = activeGroupEvaluations.stream()
                .filter(e -> {
                    if (query.isEmpty()) return true;
                    String desig = e.getDesignation() != null ? e.getDesignation().toLowerCase() : "";
                    String type = e.getType() != null ? e.getType().toLowerCase() : "";
                    return desig.contains(query) || type.contains(query);
                })
                .toList();

        List<Evaluation> conceptionList = filtered.stream()
                .filter(e -> e.getState() == null || e.getState() == EvaluationState.CONCEPTION)
                .toList();
        List<Evaluation> printedList = filtered.stream()
                .filter(e -> e.getState() == EvaluationState.PRINTED || e.getState() == EvaluationState.ARCHIVED)
                .toList();

        if (lblConceptionCount != null) lblConceptionCount.setText(String.valueOf(conceptionList.size()));
        if (lblPrintedCount != null) lblPrintedCount.setText(String.valueOf(printedList.size()));

        for (Evaluation eval : conceptionList) {
            conceptionItemsBox.getChildren().add(buildEvaluationListItem(eval));
        }
        for (Evaluation eval : printedList) {
            printedItemsBox.getChildren().add(buildEvaluationListItem(eval));
        }

        setVisibleManaged(conceptionSectionBox, !conceptionList.isEmpty());
        setVisibleManaged(evalSectionsSeparator, !conceptionList.isEmpty() && !printedList.isEmpty());
        setVisibleManaged(printedSectionBox, !printedList.isEmpty());

        boolean isEmpty = filtered.isEmpty();
        setVisibleManaged(evalListEmptyBox, isEmpty);
        if (isEmpty) {
            if (lblEvalListEmpty != null) {
                lblEvalListEmpty.setText(query.isEmpty()
                        ? "Aucune évaluation dans ce groupe"
                        : "Aucun résultat pour « " + query + " »");
            }
            if (btnEmptyCreateEval != null) {
                btnEmptyCreateEval.setVisible(query.isEmpty());
                btnEmptyCreateEval.setManaged(query.isEmpty());
                btnEmptyCreateEval.setText("Nouvelle évaluation");
                btnEmptyCreateEval.setOnAction(_ -> onNewEvaluation());
            }
        }

        int total = activeGroupEvaluations.size();
        if (lblEvalFooterCount != null) {
            lblEvalFooterCount.setText(total + " évaluation" + (total > 1 ? "s" : ""));
        }
    }

    private HBox buildEvaluationListItem(Evaluation eval) {
        boolean isSelected = activeEvaluation != null
                && activeEvaluation.getId().equals(eval.getId())
                && (currentMode == RightPaneMode.BUILDER || currentMode == RightPaneMode.CORRECTION);

        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("eval-list-item");
        if (isSelected) {
            row.getStyleClass().add("eval-list-item-active");
        }

        EvaluationState state = eval.getState() != null ? eval.getState() : EvaluationState.CONCEPTION;
        FontIcon stateIcon = switch (state) {
            case CONCEPTION -> {
                FontIcon ic = new FontIcon(Feather.EDIT_3);
                ic.setIconColor(Color.web("#b45309"));
                yield ic;
            }
            case PRINTED -> {
                FontIcon ic = new FontIcon(Feather.PRINTER);
                ic.setIconColor(Color.web("#004faa"));
                yield ic;
            }
            case ARCHIVED -> {
                FontIcon ic = new FontIcon(Feather.CHECK_CIRCLE);
                ic.setIconColor(Color.web("#15803d"));
                yield ic;
            }
        };
        stateIcon.setIconSize(15);

        VBox textBox = new VBox(2);
        HBox.setHgrow(textBox, Priority.ALWAYS);

        Label lblTitle = new Label(eval.getDesignation() != null ? eval.getDesignation() : "Sans titre");
        lblTitle.getStyleClass().add("sidebar-item-title");
        lblTitle.setMaxWidth(Double.MAX_VALUE);

        StringBuilder meta = new StringBuilder();
        if (eval.getCreatedAt() != null) {
            meta.append(eval.getCreatedAt().format(DATE_FMT));
        }
        int qCount = eval.getQuestions() != null ? eval.getQuestions().size() : 0;
        if (!meta.isEmpty()) meta.append(" • ");
        meta.append(qCount).append(" q.");

        Label lblMeta = new Label(meta.toString());
        lblMeta.getStyleClass().add("sidebar-item-subtitle");

        textBox.getChildren().addAll(lblTitle, lblMeta);

        Button btnMenu = new Button();
        btnMenu.getStyleClass().add("sidebar-item-menu-btn");
        FontIcon dots = new FontIcon(Feather.MORE_VERTICAL);
        dots.setIconSize(13);
        btnMenu.setGraphic(dots);

        ContextMenu contextMenu = buildEvaluationContextMenu(eval);
        btnMenu.setOnAction(e -> {
            e.consume();
            contextMenu.show(btnMenu, Side.BOTTOM, 0, 2);
        });

        row.getChildren().addAll(stateIcon, textBox, btnMenu);
        row.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                selectEvaluation(eval);
            } else if (event.getButton() == MouseButton.SECONDARY) {
                contextMenu.show(row, event.getScreenX(), event.getScreenY());
            }
        });

        return row;
    }

    private ContextMenu buildEvaluationContextMenu(Evaluation eval) {
        ContextMenu menu = new ContextMenu();
        EvaluationState state = eval.getState() != null ? eval.getState() : EvaluationState.CONCEPTION;

        MenuItem itemOpen = new MenuItem(state == EvaluationState.CONCEPTION ? "Ouvrir le concepteur" : "Ouvrir le tableau de bord");
        itemOpen.setGraphic(new FontIcon(state == EvaluationState.CONCEPTION ? Feather.EDIT_3 : Feather.BAR_CHART_2));
        itemOpen.setOnAction(_ -> selectEvaluation(eval));

        MenuItem itemDuplicate = new MenuItem("Dupliquer en brouillon");
        itemDuplicate.setGraphic(new FontIcon(Feather.COPY));
        itemDuplicate.setOnAction(_ -> {
            Optional<Evaluation> copy = EvaluationDialogHelper.duplicateEvaluation(eval, evaluationService, notificationService);
            copy.ifPresent(created -> {
                refreshSidebar();
                selectEvaluation(created);
            });
        });

        menu.getItems().addAll(itemOpen, itemDuplicate);

        if (state == EvaluationState.PRINTED || state == EvaluationState.ARCHIVED) {
            MenuItem itemPdf = new MenuItem("Voir le sujet PDF");
            itemPdf.setGraphic(new FontIcon(Feather.FILE_TEXT));
            itemPdf.setOnAction(_ -> openPdfForEvaluation(eval));

            MenuItem itemReset = new MenuItem("Repasser en conception");
            itemReset.setGraphic(new FontIcon(Feather.ROTATE_CCW));
            itemReset.setOnAction(_ -> {
                if (EvaluationDialogHelper.confirmAndResetToConception(eval, evaluationService, notificationService)) {
                    onEvaluationStateChanged(eval.getId());
                }
            });

            menu.getItems().addAll(itemPdf, itemReset);
        }

        MenuItem itemDelete = new MenuItem("Supprimer");
        itemDelete.setGraphic(new FontIcon(Feather.TRASH_2));
        itemDelete.setOnAction(_ -> {
            boolean wasActive = activeEvaluation != null && activeEvaluation.getId().equals(eval.getId());
            if (EvaluationDialogHelper.confirmAndDeleteEvaluation(eval, evaluationService, notificationService)) {
                refreshSidebar();
                if (wasActive) {
                    if (!activeGroupEvaluations.isEmpty()) {
                        selectEvaluation(activeGroupEvaluations.getFirst());
                    } else {
                        selectStudents();
                    }
                }
            }
        });

        menu.getItems().addAll(new SeparatorMenuItem(), itemDelete);
        return menu;
    }

    private void openPdfForEvaluation(Evaluation eval) {
        if (eval == null || documentService == null) return;
        File pdf = documentService.getGeneratedPdfFile(eval.getId());
        if (pdf != null && pdf.exists()) {
            Runnable back = () -> selectEvaluation(eval);
            openPdfViewer(pdf, "Sujet : " + eval.getDesignation(), back);
        } else {
            notificationService.showWarning("Fichier introuvable", "Le sujet PDF n'a pas été trouvé pour cette évaluation.");
        }
    }

    // =========================================================================
    // ACTIONS UTILISATEUR (GROUPES, ÉVALUATIONS, REPLI, RECHERCHE)
    // =========================================================================

    @FXML
    public void onNewGroup() {
        Optional<Group> created = GroupDialogHelper.showGroupDialog(
                null, getOwnerWindow(), groupService, imageStorageService, notificationService);
        created.ifPresent(this::selectGroup);
    }

    private void editGroup(Group group) {
        Optional<Group> updated = GroupDialogHelper.showGroupDialog(
                group, getOwnerWindow(), groupService, imageStorageService, notificationService);
        updated.ifPresent(saved -> {
            refreshSidebar();
            if (activeGroup != null && activeGroup.getId().equals(saved.getId())) {
                activeGroup = saved;
                if (currentMode == RightPaneMode.STUDENTS) {
                    updateWorkspaceHeader("Étudiants & Inscriptions", formatGroupSubtitle(saved), null, null, false);
                }
            }
        });
    }

    private void deleteGroup(Group group) {
        if (GroupDialogHelper.confirmAndDeleteGroup(group, groupService, notificationService)) {
            refreshAll();
        }
    }

    @FXML
    public void onGroupMenuClicked() {
        if (activeGroup == null || btnGroupMenu == null) return;
        buildGroupContextMenu(activeGroup).show(btnGroupMenu, Side.BOTTOM, 0, 4);
    }

    @FXML
    public void onNewEvaluation() {
        if (activeGroup == null) {
            onNewGroup();
            return;
        }
        Optional<Evaluation> created = EvaluationDialogHelper.showCreateEvaluationDialog(
                activeGroup, getOwnerWindow(), evaluationService, notificationService);
        created.ifPresent(eval -> {
            refreshSidebar();
            selectEvaluation(eval);
        });
    }

    @FXML
    public void toggleEvalColumn() {
        evalColumnVisible = !evalColumnVisible;
        setVisibleManaged(evalListColumn, evalColumnVisible);
        setVisibleManaged(btnExpandSidebar, !evalColumnVisible);
    }

    @FXML
    public void toggleEvalSearch() {
        if (evalSearchBox == null) return;
        boolean show = !evalSearchBox.isVisible();
        setVisibleManaged(evalSearchBox, show);
        if (show && evalSearchField != null) {
            evalSearchField.requestFocus();
            evalSearchField.selectAll();
        } else if (!show && evalSearchField != null) {
            evalSearchField.clear();
        }
    }

    @FXML
    public void clearEvalSearch() {
        if (evalSearchField != null) {
            evalSearchField.clear();
        }
        setVisibleManaged(evalSearchBox, false);
    }

    // =========================================================================
    // VUES DU PANNEAU PRINCIPAL (COLONNE 3) & COMPATIBILITÉ CONTRÔLEURS ENFANTS
    // =========================================================================

    private void openEvaluationBuilderInternal(Evaluation evaluation) {
        this.currentMode = RightPaneMode.BUILDER;
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/evaluation-builder-view.fxml"));
            loader.setControllerFactory(applicationContext::getBean);
            Node view = loader.load();
            EvaluationBuilderController controller = loader.getController();
            controller.loadEvaluation(evaluation.getId());
            setContentNode(view);
            updateWorkspaceHeaderForEvaluation(evaluation);
            setWorkspaceActions(controller.getHeaderActions());
        } catch (IOException e) {
            log.error("Échec de l'ouverture du concepteur d'évaluation", e);
        }
    }

    private void openCorrectionDashboardInternal(Group group, Evaluation evaluation) {
        this.currentMode = RightPaneMode.CORRECTION;
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/correction-view.fxml"));
            loader.setControllerFactory(applicationContext::getBean);
            Node view = loader.load();
            CorrectionViewController controller = loader.getController();
            controller.openEvaluation(group, evaluation.getId());
            setContentNode(view);
            updateWorkspaceHeaderForEvaluation(evaluation);
            setWorkspaceActions(controller.getHeaderActions());
        } catch (IOException e) {
            log.error("Échec de l'ouverture du tableau de bord de correction", e);
        }
    }

    private void showWelcomePane() {
        this.currentMode = RightPaneMode.WELCOME;
        updateSettingsButtonActive(false);
        clearWorkspaceActions();

        VBox welcome = new VBox(14);
        welcome.setAlignment(Pos.CENTER);
        welcome.getStyleClass().add("welcome-pane");

        FontIcon icon = new FontIcon(Feather.LAYERS);
        icon.setIconSize(44);
        icon.setIconColor(Color.web("#004faa"));

        Label title = new Label("Bienvenue dans EvalStudio");
        title.setStyle("-fx-font-size: 20px; -fx-font-weight: 700; -fx-text-fill: -color-fg-default;");

        Label subtitle = new Label("Créez votre premier groupe pour gérer vos étudiants, concevoir vos QCM et corriger vos copies.");
        subtitle.setWrapText(true);
        subtitle.setStyle("-fx-font-size: 13px; -fx-text-fill: -color-fg-muted; -fx-text-alignment: center;");
        subtitle.setMaxWidth(420);

        Button btnCreate = new Button("Créer un groupe");
        btnCreate.getStyleClass().add("btn-primary");
        btnCreate.setGraphic(new FontIcon(Feather.PLUS));
        btnCreate.setOnAction(_ -> onNewGroup());

        welcome.getChildren().addAll(icon, title, subtitle, btnCreate);
        setContentNode(welcome);
        updateWorkspaceHeader("EvalStudio", "Aucun groupe sélectionné", null, null, false);
    }

    public void setActiveEvaluation(Evaluation evaluation) {
        this.activeEvaluation = evaluation;
        if (evaluation != null) {
            updateWorkspaceHeaderForEvaluation(evaluation);
            refreshSidebar();
        }
    }

    public void clearActiveEvaluation() {
        this.activeEvaluation = null;
        renderEvaluationsSidebar();
    }

    public void showGroupsView() {
        refreshAll();
    }

    public void showEvaluationsForGroup(String groupId) {
        Group group = resolveGroup(groupId);
        if (group != null) {
            selectGroup(group);
        } else {
            refreshAll();
        }
    }

    public void showCorrectionForEvaluation(String groupId, String evaluationId) {
        Group group = resolveGroup(groupId);
        if (group != null) {
            this.activeGroup = group;
        }
        if (evaluationId == null || evaluationId.isBlank()) {
            showEvaluationsForGroup(group != null ? group.getId() : groupId);
            return;
        }
        try {
            Evaluation eval = evaluationService.getEvaluation(evaluationId);
            if (eval != null) {
                refreshSidebar();
                selectEvaluation(eval);
                return;
            }
        } catch (Exception e) {
            log.warn("Évaluation introuvable : {}", evaluationId, e);
        }
        refreshSidebar();
    }

    public void openEvaluationBuilder(String evaluationId) {
        if (evaluationId == null || evaluationId.isBlank()) return;
        try {
            Evaluation eval = evaluationService.getEvaluation(evaluationId);
            if (eval != null) {
                refreshSidebar();
                selectEvaluation(eval);
            }
        } catch (Exception e) {
            log.error("Impossible d'ouvrir le concepteur pour {}", evaluationId, e);
        }
    }

    @FXML
    public void showSettingsView() {
        if (currentMode == RightPaneMode.SETTINGS) {
            navigateBack();
            return;
        }
        Runnable restore = captureRestoreAction();
        pushOverlayBack(restore);
        this.currentMode = RightPaneMode.SETTINGS;
        updateSettingsButtonActive(true);
        renderGroupRail();
        renderEvaluationsSidebar();
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/settings-view.fxml"));
            loader.setControllerFactory(applicationContext::getBean);
            Node view = loader.load();
            setContentNode(view);
            clearWorkspaceActions();
            updateWorkspaceHeader(
                    "Paramètres & Environnement",
                    "Configuration de l'application, gestion des données locales et diagnostic",
                    AppVersion.getVersion(),
                    "-fx-background-color: -color-accent-subtle; -fx-text-fill: -color-accent-emphasis;",
                    false
            );
        } catch (IOException e) {
            log.error("Échec du chargement de la vue Paramètres", e);
        }
    }

    public void openPdfViewer(File pdfFile, String title, Runnable backAction) {
        Runnable safeBack = () -> {
            try {
                PdfViewerController pvc = applicationContext.getBean(PdfViewerController.class);
                pvc.closeCurrentDocument();
            } catch (Exception _) {
            }
            if (backAction != null) {
                backAction.run();
            } else {
                restoreCurrentSelection();
            }
        };
        pushOverlayBack(safeBack);
        this.currentMode = RightPaneMode.PDF_VIEWER;
        updateSettingsButtonActive(false);
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/views/pdf-viewer-view.fxml"));
            loader.setControllerFactory(applicationContext::getBean);
            Node view = loader.load();
            PdfViewerController controller = loader.getController();
            controller.loadFile(pdfFile, title, safeBack);
            setContentNode(view);
            clearWorkspaceActions();
            updateWorkspaceHeader(title != null ? title : "Aperçu PDF", "Visualiseur intégré", null, null, true);
        } catch (IOException e) {
            log.error("Échec de l'ouverture du visualiseur PDF", e);
        }
    }

    @FXML
    public void navigateBack() {
        if (overlayBackStack.isEmpty()) {
            if (currentMode == RightPaneMode.SETTINGS || currentMode == RightPaneMode.PDF_VIEWER) {
                restoreCurrentSelection();
            }
            return;
        }
        isNavigatingBack = true;
        try {
            Runnable action = overlayBackStack.pop();
            updateBackButtonVisibility();
            if (action != null) {
                action.run();
            }
        } finally {
            isNavigatingBack = false;
        }
    }

    private Runnable captureRestoreAction() {
        Group prevGroup = activeGroup;
        Evaluation prevEval = activeEvaluation;
        RightPaneMode prevMode = currentMode;
        return () -> {
            updateSettingsButtonActive(false);
            if (prevMode == RightPaneMode.STUDENTS && prevGroup != null) {
                activeGroup = prevGroup;
                selectStudents();
            } else if ((prevMode == RightPaneMode.BUILDER || prevMode == RightPaneMode.CORRECTION) && prevEval != null) {
                try {
                    Evaluation fresh = evaluationService.getEvaluation(prevEval.getId());
                    selectEvaluation(fresh != null ? fresh : prevEval);
                } catch (Exception _) {
                    selectGroup(prevGroup);
                }
            } else if (prevGroup != null) {
                selectGroup(prevGroup);
            } else {
                refreshAll();
            }
        };
    }

    private void restoreCurrentSelection() {
        updateSettingsButtonActive(false);
        if (activeEvaluation != null) {
            selectEvaluation(activeEvaluation);
        } else if (activeGroup != null) {
            selectStudents();
        } else {
            refreshAll();
        }
    }

    private void pushOverlayBack(Runnable backAction) {
        if (isNavigatingBack || backAction == null) return;
        overlayBackStack.push(backAction);
        updateBackButtonVisibility();
    }

    private void clearOverlayStack() {
        overlayBackStack.clear();
        updateBackButtonVisibility();
    }

    private void updateBackButtonVisibility() {
        boolean show = currentMode == RightPaneMode.PDF_VIEWER && !overlayBackStack.isEmpty();
        setVisibleManaged(btnWorkspaceBack, show);
    }

    private void updateSettingsButtonActive(boolean active) {
        if (btnSettings == null) return;
        btnSettings.getStyleClass().remove("rail-action-btn-active");
        if (active) {
            btnSettings.getStyleClass().add("rail-action-btn-active");
        }
    }

    private void updateWorkspaceHeaderForEvaluation(Evaluation evaluation) {
        if (evaluation == null) return;
        EvaluationState state = evaluation.getState() != null ? evaluation.getState() : EvaluationState.CONCEPTION;

        String badgeText = switch (state) {
            case CONCEPTION -> "En conception";
            case PRINTED -> "Imprimé";
            case ARCHIVED -> "Corrigé";
        };
        String badgeStyle = switch (state) {
            case CONCEPTION -> "-fx-background-color: #fef3c7; -fx-text-fill: #b45309;";
            case PRINTED -> "-fx-background-color: #dbeafe; -fx-text-fill: #1d4ed8;";
            case ARCHIVED -> "-fx-background-color: #dcfce7; -fx-text-fill: #15803d;";
        };

        StringBuilder sub = new StringBuilder();
        if (evaluation.getType() != null && !evaluation.getType().isBlank()) {
            sub.append(evaluation.getType());
        }
        int qCount = evaluation.getQuestions() != null ? evaluation.getQuestions().size() : 0;
        if (!sub.isEmpty()) sub.append(" • ");
        sub.append(qCount).append(" question").append(qCount > 1 ? "s" : "");
        if (evaluation.getDuration() != null) {
            sub.append(" • ").append(evaluation.getDuration().toMinutes()).append(" min");
        }

        updateWorkspaceHeader(
                evaluation.getDesignation() != null ? evaluation.getDesignation() : "Évaluation",
                sub.toString(),
                badgeText,
                badgeStyle,
                false
        );
    }

    private void updateWorkspaceHeader(String title, String subtitle, String badgeText, String badgeStyle, boolean showBack) {
        if (lblWorkspaceTitle != null) {
            lblWorkspaceTitle.setText(title != null ? title : "");
        }
        if (lblWorkspaceSubtitle != null) {
            boolean hasSub = subtitle != null && !subtitle.isBlank();
            lblWorkspaceSubtitle.setText(hasSub ? subtitle : "");
            setVisibleManaged(lblWorkspaceSubtitle, hasSub);
        }
        if (lblWorkspaceStateBadge != null) {
            boolean hasBadge = badgeText != null && !badgeText.isBlank();
            lblWorkspaceStateBadge.setText(hasBadge ? badgeText : "");
            if (hasBadge && badgeStyle != null) {
                lblWorkspaceStateBadge.setStyle(badgeStyle);
            }
            setVisibleManaged(lblWorkspaceStateBadge, hasBadge);
        }
        setVisibleManaged(btnWorkspaceBack, showBack);
    }

    public void setWorkspaceActions(Node... nodes) {
        if (workspaceActionsBox == null) return;
        workspaceActionsBox.getChildren().clear();
        if (nodes != null) {
            for (Node n : nodes) {
                if (n != null) {
                    workspaceActionsBox.getChildren().add(n);
                }
            }
        }
        setVisibleManaged(workspaceActionsBox, !workspaceActionsBox.getChildren().isEmpty());
    }

    public void clearWorkspaceActions() {
        if (workspaceActionsBox == null) return;
        workspaceActionsBox.getChildren().clear();
        setVisibleManaged(workspaceActionsBox, false);
    }

    // =========================================================================
    // UTILITAIRES, RACCOURCIS CLAVIER & TOASTS
    // =========================================================================

    private Group resolveGroup(String groupId) {
        if (groupId != null && !groupId.isBlank()) {
            try {
                return groupService.getGroup(groupId);
            } catch (Exception _) {
                log.warn("Groupe introuvable : {}", groupId);
            }
        }
        if (activeGroup != null) return activeGroup;
        List<Group> groups = groupService.getAllGroups();
        return groups.isEmpty() ? null : groups.getFirst();
    }

    private String formatGroupSubtitle(Group group) {
        if (group == null) return "";
        StringBuilder sb = new StringBuilder();
        if (group.getSection() != null && !group.getSection().isBlank()) {
            sb.append(group.getSection());
        }
        if (group.getYear() != null && !group.getYear().isBlank()) {
            if (!sb.isEmpty()) sb.append(" • ");
            sb.append(group.getYear());
        }
        return sb.toString();
    }

    private Window getOwnerWindow() {
        return (contentArea != null && contentArea.getScene() != null)
                ? contentArea.getScene().getWindow()
                : null;
    }

    private static void setVisibleManaged(Node node, boolean visible) {
        if (node != null) {
            node.setVisible(visible);
            node.setManaged(visible);
        }
    }

    public void setStatus(String message) {
        if (statusLabel != null) {
            statusLabel.setText(message);
        }
    }

    private void setContentNode(Node view) {
        if (contentArea == null) return;
        if (toastContainer != null) {
            contentArea.getChildren().setAll(view, toastContainer);
        } else {
            contentArea.getChildren().setAll(view);
        }
    }

    private void setupShortcutsListener() {
        if (contentArea != null) {
            contentArea.sceneProperty().addListener((_, _, newScene) -> {
                if (newScene != null) {
                    setupKeyboardShortcuts(newScene);
                }
            });
        }
    }

    private void setupKeyboardShortcuts(Scene scene) {
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.B, KeyCombination.CONTROL_DOWN), this::toggleEvalColumn);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN), this::focusSearchShortcut);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.N, KeyCombination.CONTROL_DOWN), this::onNewEvaluation);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ESCAPE), this::navigateBack);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.LEFT, KeyCombination.ALT_DOWN), this::navigateBack);
    }

    private void focusSearchShortcut() {
        if (workspaceActionsBox != null && workspaceActionsBox.isVisible()) {
            TextField headerSearch = findSearchField(workspaceActionsBox);
            if (headerSearch != null && headerSearch.isVisible()) {
                headerSearch.requestFocus();
                headerSearch.selectAll();
                return;
            }
        }
        if (contentArea != null) {
            TextField innerSearch = findSearchField(contentArea);
            if (innerSearch != null && innerSearch.isVisible()) {
                innerSearch.requestFocus();
                innerSearch.selectAll();
                return;
            }
        }
        if (!evalColumnVisible) {
            toggleEvalColumn();
        }
        if (evalSearchBox != null && !evalSearchBox.isVisible()) {
            toggleEvalSearch();
        } else if (evalSearchField != null) {
            evalSearchField.requestFocus();
            evalSearchField.selectAll();
        }
    }

    private TextField findSearchField(Node root) {
        if (root instanceof TextField tf) {
            if (tf.getStyleClass().contains("search-field")
                    || (tf.getPromptText() != null && tf.getPromptText().toLowerCase().contains("recherch"))) {
                return tf;
            }
        }
        if (root instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                TextField found = findSearchField(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private VBox getOrCreateToastContainer() {
        if (toastContainer == null) {
            toastContainer = new VBox(8);
            toastContainer.setAlignment(Pos.BOTTOM_RIGHT);
            toastContainer.setMaxWidth(440);
            toastContainer.setPickOnBounds(false);
            StackPane.setAlignment(toastContainer, Pos.BOTTOM_RIGHT);
            StackPane.setMargin(toastContainer, new Insets(0, 24, 24, 0));
        }
        if (contentArea != null && !contentArea.getChildren().contains(toastContainer)) {
            contentArea.getChildren().add(toastContainer);
        }
        return toastContainer;
    }

    @Override
    public void showToast(String title, String message, NotificationService.ToastType type) {
        if (contentArea == null) return;
        VBox container = getOrCreateToastContainer();

        HBox toast = new HBox(12);
        toast.getStyleClass().add("toast-container");
        toast.setMaxWidth(420);
        toast.setPickOnBounds(true);

        record ToastVisual(String styleClass, Feather feather, String iconColor, String titleColor, String defaultTitle) {}
        ToastVisual visual = switch (type) {
            case SUCCESS -> new ToastVisual("toast-success", Feather.CHECK_CIRCLE, "#1b8744", "#1b8744", "Succès");
            case ERROR -> new ToastVisual("toast-error", Feather.ALERT_OCTAGON, "#ba1a1a", "#ba1a1a", "Erreur");
            case WARNING -> new ToastVisual("toast-warning", Feather.ALERT_TRIANGLE, "#d97706", "#b45309", "Attention");
            case null, default -> new ToastVisual("toast-info", Feather.INFO, "#004faa", "#004faa", "Information");
        };

        toast.getStyleClass().add(visual.styleClass());
        FontIcon icon = new FontIcon(visual.feather());
        icon.setIconColor(Color.web(visual.iconColor()));
        icon.setIconSize(20);

        VBox textContainer = new VBox(2);
        HBox.setHgrow(textContainer, Priority.ALWAYS);

        String effectiveTitle = (title != null && !title.isBlank()) ? title : visual.defaultTitle();
        Label lblTitle = new Label(effectiveTitle);
        lblTitle.getStyleClass().add("toast-title");
        lblTitle.setStyle("-fx-text-fill: " + visual.titleColor() + ";");

        Label lblMessage = new Label(message != null ? message : "");
        lblMessage.getStyleClass().add("toast-message");
        lblMessage.setWrapText(true);

        textContainer.getChildren().addAll(lblTitle, lblMessage);

        Button btnClose = new Button();
        btnClose.getStyleClass().add("card-action-btn");
        FontIcon xIcon = new FontIcon(Feather.X);
        xIcon.setIconSize(13);
        btnClose.setGraphic(xIcon);

        toast.getChildren().addAll(icon, textContainer, btnClose);
        toast.setOpacity(0.0);

        container.getChildren().add(toast);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(200), toast);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);

        PauseTransition pause = new PauseTransition(Duration.millis(4000));
        FadeTransition fadeOut = new FadeTransition(Duration.millis(250), toast);
        fadeOut.setFromValue(1.0);
        fadeOut.setToValue(0.0);
        fadeOut.setOnFinished(_ -> container.getChildren().remove(toast));

        SequentialTransition seq = new SequentialTransition(fadeIn, pause, fadeOut);

        btnClose.setOnAction(_ -> {
            seq.stop();
            FadeTransition quickFade = new FadeTransition(Duration.millis(150), toast);
            quickFade.setFromValue(toast.getOpacity());
            quickFade.setToValue(0.0);
            quickFade.setOnFinished(_ -> container.getChildren().remove(toast));
            quickFade.play();
        });

        seq.play();
    }
}

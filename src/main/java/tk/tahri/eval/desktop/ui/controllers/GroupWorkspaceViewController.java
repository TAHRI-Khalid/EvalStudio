package tk.tahri.eval.desktop.ui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppContext;
import tk.tahri.eval.desktop.model.Group;

import java.net.URL;
import java.util.ResourceBundle;

public class GroupWorkspaceViewController implements Initializable {

    private static final Logger log = LoggerFactory.getLogger(GroupWorkspaceViewController.class);

    @FXML private TabPane workspaceTabPane;
    @FXML private Tab tabStudents;
    @FXML private Tab tabEvaluations;

    private final AppContext applicationContext;
    private final MainLayoutController mainLayoutController;

    private StudentsViewController studentsController;
    private EvaluationsViewController evaluationsController;
    private Group currentGroup;

    public GroupWorkspaceViewController(AppContext applicationContext,
                                        MainLayoutController mainLayoutController) {
        this.applicationContext = applicationContext;
        this.mainLayoutController = mainLayoutController;
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupTabs();
    }

    private void setupTabs() {
        tabStudents.setGraphic(new FontIcon(Feather.USERS));
        tabEvaluations.setGraphic(new FontIcon(Feather.FILE_TEXT));

        try {
            FXMLLoader sLoader = new FXMLLoader(getClass().getResource("/views/students-view.fxml"));
            sLoader.setControllerFactory(applicationContext::getBean);
            Node sNode = sLoader.load();
            this.studentsController = sLoader.getController();
            tabStudents.setContent(sNode);

            FXMLLoader eLoader = new FXMLLoader(getClass().getResource("/views/evaluations-view.fxml"));
            eLoader.setControllerFactory(applicationContext::getBean);
            Node eNode = eLoader.load();
            this.evaluationsController = eLoader.getController();
            tabEvaluations.setContent(eNode);

            workspaceTabPane.getSelectionModel().selectedItemProperty().addListener((_, _, newTab) -> {
                if (currentGroup == null) return;
                if (newTab == tabStudents && studentsController != null) {
                    studentsController.loadStudents(currentGroup.getId());
                    if (mainLayoutController != null) {
                        mainLayoutController.clearActiveEvaluation();
                    }
                } else if (newTab == tabEvaluations && evaluationsController != null) {
                    evaluationsController.loadEvaluations(currentGroup.getId());
                    if (mainLayoutController != null) {
                        mainLayoutController.clearActiveEvaluation();
                    }
                }
            });
        } catch (Exception e) {
            log.error("Erreur lors du chargement des onglets de l'espace de travail du groupe", e);
        }
    }

    public void setGroup(Group group) {
        this.currentGroup = group;
        if (studentsController != null) {
            studentsController.setGroup(group);
        }
        if (evaluationsController != null) {
            evaluationsController.setGroup(group);
        }
    }

    public void selectTab(int tabIndex) {
        if (tabIndex >= 0 && tabIndex < workspaceTabPane.getTabs().size()) {
            workspaceTabPane.getSelectionModel().select(tabIndex);
            if (mainLayoutController != null) {
                mainLayoutController.clearActiveEvaluation();
            }
        }
    }

    public void selectGroupAndTab(Group group, int tabIndex) {
        setGroup(group);
        selectTab(tabIndex);
    }
}

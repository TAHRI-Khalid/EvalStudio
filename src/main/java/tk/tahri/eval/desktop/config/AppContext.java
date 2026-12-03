package tk.tahri.eval.desktop.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.db.jdbc.JdbcBlueprintPaperAssessmentRepository;
import tk.tahri.eval.desktop.db.jdbc.JdbcEnrollmentRepository;
import tk.tahri.eval.desktop.db.jdbc.JdbcEvaluationRepository;
import tk.tahri.eval.desktop.db.jdbc.JdbcGroupRepository;
import tk.tahri.eval.desktop.db.jdbc.JdbcUncorrectedPageRepository;
import tk.tahri.eval.desktop.document.repositories.BlueprintPaperAssessmentRepository;
import tk.tahri.eval.desktop.document.repositories.UncorrectedPageRepository;
import tk.tahri.eval.desktop.document.services.CheckboxClassifier;
import tk.tahri.eval.desktop.document.services.DocumentProcessingService;
import tk.tahri.eval.desktop.document.services.DocumentService;
import tk.tahri.eval.desktop.document.services.GradeService;
import tk.tahri.eval.desktop.document.services.UncorrectedPageService;
import tk.tahri.eval.desktop.repository.EnrollmentRepository;
import tk.tahri.eval.desktop.repository.EvaluationRepository;
import tk.tahri.eval.desktop.repository.GroupRepository;
import tk.tahri.eval.desktop.service.BackupService;
import tk.tahri.eval.desktop.service.EvaluationService;
import tk.tahri.eval.desktop.service.GroupService;
import tk.tahri.eval.desktop.service.ImageStorageService;
import tk.tahri.eval.desktop.service.QuestionExcelService;
import tk.tahri.eval.desktop.service.StudentExcelService;
import tk.tahri.eval.desktop.ui.NotificationService;
import tk.tahri.eval.desktop.ui.controllers.CorrectionViewController;
import tk.tahri.eval.desktop.ui.controllers.EvaluationBuilderController;
import tk.tahri.eval.desktop.ui.controllers.EvaluationsViewController;
import tk.tahri.eval.desktop.ui.controllers.GroupWorkspaceViewController;
import tk.tahri.eval.desktop.ui.controllers.GroupsViewController;
import tk.tahri.eval.desktop.ui.controllers.MainLayoutController;
import tk.tahri.eval.desktop.ui.controllers.PdfViewerController;
import tk.tahri.eval.desktop.ui.controllers.SettingsViewController;
import tk.tahri.eval.desktop.ui.controllers.StudentsViewController;

import java.util.Map;

/**
 * Conteneur léger d'assemblage manuel des dépendances (zéro réflexion, démarrage instantané).
 * Remplace Spring ApplicationContext pour l'ensemble des repositories, services et contrôleurs JavaFX.
 */
public class AppContext implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AppContext.class);

    private final DatabaseManager databaseManager;

    private final GroupRepository groupRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final EvaluationRepository evaluationRepository;
    private final BlueprintPaperAssessmentRepository blueprintPaperAssessmentRepository;
    private final UncorrectedPageRepository uncorrectedPageRepository;

    private final ImageStorageService imageStorageService;
    private final CheckboxClassifier checkboxClassifier;
    private final EvaluationService evaluationService;
    private final GroupService groupService;
    private final GradeService gradeService;
    private final DocumentService documentService;
    private final DocumentProcessingService documentProcessingService;

    private final Map<Class<?>, Object> controllers;

    public static AppContext createDefault() {
        AppPaths.init();
        return new AppContext(DatabaseManager.forDefaultFileDatabase());
    }

    public static AppContext createForTests(String dbName) {
        AppPaths.init();
        return new AppContext(DatabaseManager.forInMemoryDatabase(dbName));
    }

    public AppContext(DatabaseManager databaseManager) {
        long startNanos = System.nanoTime();

        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        this.databaseManager = databaseManager;
        AppPreferences appPreferences = new AppPreferences();

        // Repositories JDBC
        this.groupRepository = new JdbcGroupRepository(databaseManager);
        this.enrollmentRepository = new JdbcEnrollmentRepository(databaseManager);
        this.evaluationRepository = new JdbcEvaluationRepository(databaseManager, objectMapper);
        this.blueprintPaperAssessmentRepository = new JdbcBlueprintPaperAssessmentRepository(databaseManager, objectMapper);
        this.uncorrectedPageRepository = new JdbcUncorrectedPageRepository(databaseManager);

        // Services métier
        this.imageStorageService = new ImageStorageService();
        StudentExcelService studentExcelService = new StudentExcelService();
        QuestionExcelService questionExcelService = new QuestionExcelService();
        NotificationService notificationService = new NotificationService();
        this.checkboxClassifier = new CheckboxClassifier(AppPaths.getModelPath().toString());
        UncorrectedPageService uncorrectedPageService = new UncorrectedPageService(uncorrectedPageRepository);
        this.evaluationService = new EvaluationService(
                evaluationRepository, blueprintPaperAssessmentRepository, uncorrectedPageRepository, databaseManager);
        this.groupService = new GroupService(
                groupRepository, enrollmentRepository, imageStorageService, studentExcelService, evaluationService, databaseManager);
        this.gradeService = new GradeService(evaluationRepository, blueprintPaperAssessmentRepository);
        this.documentService = new DocumentService(
                evaluationRepository, enrollmentRepository, groupRepository, blueprintPaperAssessmentRepository, gradeService);
        this.documentProcessingService = new DocumentProcessingService(
                evaluationRepository, blueprintPaperAssessmentRepository, uncorrectedPageService, checkboxClassifier);
        BackupService backupService = new BackupService(databaseManager, groupRepository, objectMapper);

        // Contrôleurs UI (MainLayoutController instancié en premier : aucune dépendance circulaire)
        MainLayoutController mainLayoutController = new MainLayoutController(this, groupService, notificationService);
        GroupWorkspaceViewController groupWorkspaceViewController = new GroupWorkspaceViewController(this, mainLayoutController);
        GroupsViewController groupsViewController = new GroupsViewController(
                groupService, notificationService, mainLayoutController, imageStorageService);
        StudentsViewController studentsViewController = new StudentsViewController(
                groupService, notificationService);
        EvaluationsViewController evaluationsViewController = new EvaluationsViewController(
                groupService, evaluationService, documentService, notificationService, appPreferences, mainLayoutController);
        EvaluationBuilderController evaluationBuilderController = new EvaluationBuilderController(
                evaluationService, groupService, documentService, documentProcessingService,
                notificationService, mainLayoutController, imageStorageService, questionExcelService);
        CorrectionViewController correctionViewController = new CorrectionViewController(
                groupService, evaluationService, documentProcessingService, documentService,
                gradeService, notificationService, appPreferences, mainLayoutController);
        PdfViewerController pdfViewerController = new PdfViewerController(notificationService);
        SettingsViewController settingsViewController = new SettingsViewController(
                appPreferences, notificationService, groupService, checkboxClassifier, backupService);

        this.controllers = Map.of(
                MainLayoutController.class, mainLayoutController,
                GroupWorkspaceViewController.class, groupWorkspaceViewController,
                GroupsViewController.class, groupsViewController,
                StudentsViewController.class, studentsViewController,
                EvaluationsViewController.class, evaluationsViewController,
                EvaluationBuilderController.class, evaluationBuilderController,
                CorrectionViewController.class, correctionViewController,
                PdfViewerController.class, pdfViewerController,
                SettingsViewController.class, settingsViewController
        );

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        log.info("AppContext initialisé en {} ms", elapsedMs);
    }

    @SuppressWarnings("unchecked")
    public <T> T getBean(Class<T> type) {
        Object bean = controllers.get(type);
        if (bean == null) {
            throw new IllegalArgumentException("Aucun composant enregistré pour le type : " + type.getName());
        }
        return (T) bean;
    }

    /**
     * Précharge le modèle ONNX en arrière-plan sur un thread virtuel daemon,
     * après l'affichage de la fenêtre principale, afin de ne jamais bloquer le démarrage.
     */
    public void prewarmVisionAsync() {
        Thread.ofVirtual().name("EvalVisionPrewarm").start(() -> {
            try {
                checkboxClassifier.ensureInitialized();
            } catch (Exception e) {
                log.debug("Préchargement IA reporté : {}", e.getMessage());
            }
        });
    }

    public DatabaseManager databaseManager() { return databaseManager; }
    public GroupRepository groupRepository() { return groupRepository; }
    public EnrollmentRepository enrollmentRepository() { return enrollmentRepository; }
    public EvaluationRepository evaluationRepository() { return evaluationRepository; }
    public BlueprintPaperAssessmentRepository blueprintPaperAssessmentRepository() { return blueprintPaperAssessmentRepository; }
    public UncorrectedPageRepository uncorrectedPageRepository() { return uncorrectedPageRepository; }
    public ImageStorageService imageStorageService() { return imageStorageService; }
    public EvaluationService evaluationService() { return evaluationService; }
    public GroupService groupService() { return groupService; }
    public GradeService gradeService() { return gradeService; }
    public DocumentService documentService() { return documentService; }
    public DocumentProcessingService documentProcessingService() { return documentProcessingService; }

    @Override
    public void close() {
        try {
            checkboxClassifier.close();
        } catch (Exception e) {
            log.warn("Erreur lors de la fermeture de CheckboxClassifier : {}", e.getMessage());
        }
        try {
            databaseManager.close();
        } catch (Exception e) {
            log.warn("Erreur lors de la fermeture de DatabaseManager : {}", e.getMessage());
        }
    }
}

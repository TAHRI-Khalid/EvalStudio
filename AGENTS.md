# AGENTS.md — eval_desktop (EvalStudio)

Guide destiné aux agents d'IA et développeurs travaillant sur ce dépôt. Ce document résume l'architecture, la stack technique, les conventions et les invariants du projet.

---

## 1. Vue d'ensemble du projet

**EvalStudio** (`eval_desktop`) est une application Desktop autonome d'évaluation QCM et de correction automatisée de copies d'examens imprimées.
L'application prend en charge tout le cycle de vie :
1. **Conception des examens** (QCM à choix uniques/multiples, barème positif/négatif, mélange aléatoire des questions et options, recto/verso, export PDF avec repères de calage).
2. **Gestion des groupes et étudiants** (import Excel, matricules, logos d'établissements).
3. **Numérisation et traitement d'images** (alignement par homographie 100 % Java 27, détection automatique des repères et cases).
4. **Classification OMR intelligente** (inférence ONNX Runtime locale pour la détection des cases cochées).
5. **Notation et statistiques** (calcul instantané des scores, détection des réponses vides/fausses, consultation de la copie annotée).
6. **Sauvegarde et restauration** (export/import complet de la base de données H2 et des fichiers médias dans un conteneur zip sécurisé avec manifest JSON).

---

## 2. Stack technique

| Composant | Technologie | Version | Rôle |
|---|---|---|---|
| **Langage** | Java (OpenJDK) | 27 | Virtual threads, `ScopedValue`, Flexible Constructor Bodies, Records, Sealed classes, Pattern matching (`switch` + `case null`), Unnamed variables (`_`), `Math.clamp()`, `SequencedCollection`, Compact Object Headers |
| **Conteneur applicatif** | `AppContext` (Java pur) | — | Assemblage manuel sans réflexion (démarrage ~100 ms), zéro Spring Boot |
| **Framework UI** | JavaFX + AtlantaFX | 27.0.1.1 / 2.0.1 | Interface graphique native (thème AtlantaFX Primer / Cupertino) |
| **Icônes** | Ikonli (Feather) | 12.3.1 | Pack d'icônes vectorielles pour les boutons et indicateurs |
| **Base de données** | H2 Database (JDBC pur) | 2.4.240 | Mode fichier autonome (`evaldb.mv.db`), `DatabaseManager` + `SchemaInitializer` |
| **Vision par ordinateur** | Moteur interne Java 27 (`VisionOps` + `GrayImage`) + TwelveMonkeys WebP | 27 / 3.15.3 | Redressement par homographie, seuillages Otsu/adaptatif, détection de repères, support WebP Java pur |
| **Inférence IA** | ONNX Runtime | 1.20.0 | Chargement paresseux (`eval_model.onnx`) pour classifier les cases à cocher |
| **Génération PDF** | Apache PDFBox | 3.0.5 | Génération vectorielle des épreuves et rapports d'évaluation |
| **Tableurs** | Apache POI | 5.4.0 | Import / Export des étudiants et questions depuis/vers Excel (.xlsx) |

---

## 3. Commandes courantes

> **Important** : Le projet nécessite un JDK 27. Définir `JAVA_HOME` vers votre JDK 27 avant d'exécuter les commandes Maven si le JDK système par défaut est différent.

```bash
# Compilation du code source
./mvnw compile

# Exécution de la suite complète de tests
./mvnw test

# Exécution ciblée d'un test
./mvnw test -Dtest=GradeServiceTest

# Lancement de l'application en mode développement
./mvnw javafx:run

# Construction du package JAR exécutable autonome
./mvnw clean package -DskipTests

# Génération des paquets natifs (jpackage AppImage/Debian/Windows/macOS)
./package-native.sh
```

---

## 4. Architecture logicielle

L'arborescence des sources est située dans `src/main/java/tk/tahri/eval/desktop/` :

```
├── config/                  Configuration globale, conteneur DI, version, chemins système
│   ├── AppContext.java      Conteneur d'assemblage manuel (table immuable des contrôleurs JavaFX)
│   ├── AppPaths.java        Résolution des dossiers OS (~/.local/share/evalstudio ou %APPDATA%) + ReentrantLock
│   ├── AppPreferences.java  Stockage atomique des préférences utilisateur (properties + ReentrantReadWriteLock)
│   └── AppVersion.java      Résolution dynamique de version (v0.3.1)
├── db/                      Couche persistance H2 JDBC pur
│   ├── DatabaseManager.java Pool H2 (DataSource/AutoCloseable) et transactions via ScopedValue<Connection>
│   ├── SchemaInitializer.java DDL CREATE TABLE IF NOT EXISTS rétrocompatible
│   └── jdbc/                Implémentations JDBC des 5 repositories
├── exception/               Hiérarchie d'exceptions métier et PDF scellée (PdfGenerationException)
├── model/                   Modèles métier Java purs (Evaluation, Question, Answer, Group, Enrollment...)
├── repository/              Interfaces des repositories métier (Group, Enrollment, Evaluation)
├── service/                 Services métier applicatifs
│   ├── BackupService.java   Export streaming et restauration atomique (.evalbackup)
│   ├── EvaluationService.java Gestion et clonage d'évaluations et questions
│   ├── QuestionExcelService.java Import/export Excel des banques de questions
│   └── dto/                 DTOs de sauvegarde (BackupManifest)
├── document/                Moteur de traitement des documents et vision
│   ├── vision/              Moteur vision 2D 100 % Java 27 (GrayImage, VisionOps)
│   ├── reports/             Générateurs PDF (AbstractAssessment scellé, OneColumnAssessment, TwoColumnAssessment, CorrectionReport)
│   ├── services/            Pipeline OCR/OMR et notation
│   │   ├── CheckboxClassifier.java  Inférence ONNX (eval_model.onnx) protégée par ReentrantReadWriteLock
│   │   ├── DocumentProcessingService.java Traitement des scans, calage et détection
│   │   ├── DocumentService.java    Coordination de la génération PDF (try-with-resources)
│   │   └── GradeService.java       Calcul des notes, pénalités et statistiques
│   └── dto/                 DTOs immuables (records) et TaskProgressTracker (suivi fluide)
└── ui/                      Couche présentation JavaFX (architecture 3 colonnes inspirée de MarkNote)
    ├── controllers/         Contrôleurs FXML singletons :
    │   ├── MainLayoutController.java          Layout 3 colonnes (Rail Groupes | Étudiants & Évaluations | Espace principal dynamique)
    │   ├── StudentsViewController.java        Gestion des étudiants & inscriptions (import/export Excel, matricules)
    │   ├── EvaluationBuilderController.java   Concepteur d'examen (questions, barème, génération PDF) pour état CONCEPTION
    │   ├── CorrectionViewController.java      Tableau de bord de correction, KPIs, notes et analyse par question pour états PRINTED/ARCHIVED
    │   ├── PdfViewerController.java           Visualiseur PDF intégré (sujets et rapports)
    │   └── SettingsViewController.java        Préférences d'export, infos H2/ONNX et sauvegardes (.evalbackup)
    ├── util/                Composants réutilisables (GroupDialogHelper, EvaluationDialogHelper, TaskProgressDialog, ImageUploadBox, AppRestartUtils)
    └── NotificationService.java Système centralisé de notifications toast
```

Ressources (`src/main/resources/`) :
- `views/` : Vues FXML (`main-layout.fxml`, `students-view.fxml`, `evaluation-builder-view.fxml`, `correction-view.fxml`, `pdf-viewer-view.fxml`, `settings-view.fxml`).
- `css/` : `style.css` (styles sur mesure et surcharges AtlantaFX).
- `model/` : Poids du modèle ONNX (`eval_model.onnx`).

---

## 5. Invariants et règles de développement

1. **Intégrité de JavaFX VirtualFlow & Thread UI** :
   - Dans les `TableCell` ou `CellFactory`, ne jamais faire `getTableView().getItems().get(getIndex())` sans contrôle de bornes ; préférer `getTableRow().getItem()` ou vérifier `getIndex() < getTableView().getItems().size()`.
   - Vider la sélection du `TableView` (`getSelectionModel().clearSelection()`) avant de recharger une `ObservableList` via `setAll(...)` liée à une `SortedList` / `FilteredList` pour éviter l'apparition de lignes fantômes (*phantom rows*).
   - Toujours nettoyer le texte et le graphique (`setText(null); setGraphic(null);`) quand `empty || item == null`.
   - Les contrôleurs JavaFX étant des singletons gérés par `AppContext`, éviter d'accumuler des listeners sur des `ObservableList` persistantes lors des appels répétés à `initialize(...)`.
   - Déporter les opérations coûteuses (génération PDF, lecture/écriture disque, traitement OMR) sur des Virtual Threads (`Thread.startVirtualThread`) et réserver `Platform.runLater(...)` aux seules mises à jour de scène.

2. **Base de données H2 & Fichiers de données** :
   - Les données de l'application résident dans le répertoire déterminé par `AppPaths.getDataDir()`.
   - Le fichier de base H2 est `evaldb.mv.db`.
   - Tout accès concurrent ou restauration doit respecter la libération du verrou (`evaldb.lock.db`) et utiliser `SHUTDOWN` avant le remplacement atomique des fichiers.

3. **Format de sauvegarde (.evalbackup)** :
   - Fichier ZIP contenant un fichier `manifest.json` à la racine (avec hash SHA-256, version de l'application et nombre de fichiers), le fichier `evaldb.mv.db` et le sous-dossier `upload/`.
   - Le suivi de progression de l'export/import utilise `TaskProgressTracker` avec débit continu (buffer 64 Ko) et throttling UI à 60 ms pour garantir une barre de progression fluide.

4. **Gestion de la version applicative** :
   Lors d'une montée de version, synchroniser :
   - `pom.xml` (`<version>X.Y.Z</version>`)
   - `AppVersion.java` (`DEFAULT_FALLBACK_VERSION = "X.Y.Z"`)
   - `AppVersionTest.java` (`assertEquals("vX.Y.Z", version)`)
   - `settings-view.fxml` (`<Label fx:id="lblHeaderBadge" text="vX.Y.Z" ...>`)
   - `package-native.sh` et `package-native.ps1`
   - `.github/workflows/release.yml`

5. **Concurrence, conventions Java 27 & propreté du code** :
   - Privilégier `ScopedValue` (plutôt que `ThreadLocal`) pour la propagation de contexte immuable (`DatabaseManager.txConnection`).
   - Utiliser `Thread.ofVirtual()` / `Thread.startVirtualThread()` pour les tâches d'arrière-plan orientées I/O (sauvegarde/restauration, génération PDF, préchauffage vision) et `ReentrantLock` / `ReentrantReadWriteLock` autour des accès fichiers ou natifs (ONNX Runtime, préférences, initialisation des chemins) afin d'éviter le pinning des Virtual Threads.
   - Exploiter les fonctionnalités idiomatiques de Java 27 : classes `sealed` (`PdfGenerationException`, `AbstractAssessment`), `record` (y compris records locaux), variables anonymes `_` (JEP 456) dans les lambdas et blocs `catch`, `switch` expressions avec `case null`, Flexible Constructor Bodies (JEP 513), `Math.clamp()`, `SequencedCollection` (`getFirst()` / `getLast()`), et Text Blocks.
   - Conserver la terminologie unifiée `Group` (dans le code Java et les `fx:id` FXML ; ne pas réintroduire d'alias hérités `Course`).

6. **Packaging multi-OS & tests automatisés** :
   - Le packaging natif (`jpackage` JDK 27 + `maven-shade-plugin`) cible Linux (`.deb`, `.rpm`, `app-image`, `.jar`), Windows (`.msi`, `.zip`) et macOS ARM64 / Intel (`.dmg`, `.tar.gz`) via `package-native.sh`, `package-native.ps1` et `.github/workflows/release.yml`.
   - Veiller à ce que l'ensemble des 34 tests JUnit passent avant tout commit (`./mvnw test`).

package tk.tahri.eval.desktop.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Evaluation {

    private String id;

    public static final String TYPE_FIN_MODULE = "Évaluation de Fin de Module";
    public static final String TYPE_CONTROLE_CONTINU = "Contrôle Continu";

    private EvaluationState state = EvaluationState.CONCEPTION;

    private LocalDate createdAt = LocalDate.now();
    private String designation;
    private String type = TYPE_CONTROLE_CONTINU;
    private LocalDateTime startDateTime;
    private Duration duration = Duration.ofMinutes(60);

    private boolean sameScore = true;
    private double defaultScoreIfCorrect = 1.0;
    private double defaultScoreIfEmpty = 0.0;
    private double defaultScoreIfIncorrect = 0.0;

    private boolean questionShuffle = true;
    private boolean answersShuffle = true;
    private int columnCount = 1;
    private boolean doubleSided = true;

    private List<Question> questions = new ArrayList<>();

    private String groupId;
    private String uid;
    private boolean enable = true;

    public Evaluation() {
    }

    public static void validateScoreIfCorrect(double score) {
        if (Double.isNaN(score) || Double.isInfinite(score) || score <= 0) {
            throw new IllegalArgumentException("La note pour une réponse correcte doit être strictement positive (> 0). Valeur reçue : " + score);
        }
    }

    public static void validateScoreIfEmpty(double score) {
        if (Double.isNaN(score) || Double.isInfinite(score)) {
            throw new IllegalArgumentException("La note pour « sans réponse » doit être un nombre valide.");
        }
    }

    public static void validateScoreIfIncorrect(double score) {
        if (Double.isNaN(score) || Double.isInfinite(score) || score > 0) {
            throw new IllegalArgumentException("La note pour une réponse fausse doit être 0 ou négative (≤ 0). Valeur reçue : " + score);
        }
    }

    // Record-style accessors
    public String id() { return id; }
    public LocalDate createdAt() { return createdAt; }
    public String designation() { return designation; }
    public String type() { return type; }
    public Duration duration() { return duration; }
    public boolean sameScore() { return sameScore; }
    public double defaultScoreIfCorrect() { return defaultScoreIfCorrect; }
    public double defaultScoreIfEmpty() { return defaultScoreIfEmpty; }
    public double defaultScoreIfIncorrect() { return defaultScoreIfIncorrect; }
    public boolean questionShuffle() { return questionShuffle; }
    public boolean answersShuffle() { return answersShuffle; }
    public int columnCount() { return columnCount; }
    public boolean doubleSided() { return doubleSided; }
    public List<Question> questions() { return questions; }
    public String groupId() { return groupId; }

    // Standard JavaBeans getters & setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public EvaluationState getState() { return state; }
    public void setState(EvaluationState state) { this.state = state; }
    public LocalDate getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDate createdAt) { this.createdAt = createdAt; }
    public String getDesignation() { return designation; }
    public void setDesignation(String designation) { this.designation = designation; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public LocalDateTime getStartDateTime() { return startDateTime; }
    public void setStartDateTime(LocalDateTime startDateTime) { this.startDateTime = startDateTime; }
    public Duration getDuration() { return duration; }
    public void setDuration(Duration duration) { this.duration = duration; }
    public boolean isSameScore() { return sameScore; }
    public void setSameScore(boolean sameScore) { this.sameScore = sameScore; }
    public double getDefaultScoreIfCorrect() { return defaultScoreIfCorrect; }
    public void setDefaultScoreIfCorrect(double defaultScoreIfCorrect) {
        validateScoreIfCorrect(defaultScoreIfCorrect);
        this.defaultScoreIfCorrect = defaultScoreIfCorrect;
    }
    public double getDefaultScoreIfEmpty() { return defaultScoreIfEmpty; }
    public void setDefaultScoreIfEmpty(double defaultScoreIfEmpty) {
        validateScoreIfEmpty(defaultScoreIfEmpty);
        this.defaultScoreIfEmpty = defaultScoreIfEmpty;
    }
    public double getDefaultScoreIfIncorrect() { return defaultScoreIfIncorrect; }
    public void setDefaultScoreIfIncorrect(double defaultScoreIfIncorrect) {
        validateScoreIfIncorrect(defaultScoreIfIncorrect);
        this.defaultScoreIfIncorrect = defaultScoreIfIncorrect;
    }
    public boolean isQuestionShuffle() { return questionShuffle; }
    public void setQuestionShuffle(boolean questionShuffle) { this.questionShuffle = questionShuffle; }
    public boolean isAnswersShuffle() { return answersShuffle; }
    public void setAnswersShuffle(boolean answersShuffle) { this.answersShuffle = answersShuffle; }
    public int getColumnCount() { return columnCount; }
    public void setColumnCount(int columnCount) { this.columnCount = columnCount > 0 ? columnCount : 1; }
    public boolean isDoubleSided() { return doubleSided; }
    public void setDoubleSided(boolean doubleSided) { this.doubleSided = doubleSided; }
    public List<Question> getQuestions() { return questions; }
    public void setQuestions(List<Question> questions) { this.questions = questions != null ? questions : new ArrayList<>(); }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public boolean isEnable() { return enable; }
    public void setEnable(boolean enable) { this.enable = enable; }

    @Override
    public String toString() {
        return designation != null ? designation : "Évaluation sans nom";
    }
}

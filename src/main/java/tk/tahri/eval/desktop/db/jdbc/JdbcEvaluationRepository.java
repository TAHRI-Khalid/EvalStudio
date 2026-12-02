package tk.tahri.eval.desktop.db.jdbc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import tk.tahri.eval.desktop.db.DatabaseException;
import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Question;
import tk.tahri.eval.desktop.repository.EvaluationRepository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class JdbcEvaluationRepository implements EvaluationRepository {

    private static final TypeReference<List<Question>> QUESTIONS_LIST_TYPE = new TypeReference<>() {};

    private static final String COLUMNS = """
            "ID", "ANSWERS_SHUFFLE", "COLUMN_COUNT", "CREATED_AT", "DEFAULT_SCORE_IF_CORRECT",
            "DEFAULT_SCORE_IF_EMPTY", "DEFAULT_SCORE_IF_INCORRECT", "DESIGNATION", "DOUBLE_SIDED",
            "DURATION", "ENABLE", "GROUP_ID", "QUESTION_SHUFFLE", "QUESTIONS", "SAME_SCORE",
            "START_DATE_TIME", "STATE", "TYPE", "UID"
            """;

    private static final String MERGE_SQL = """
            MERGE INTO "EVALUATIONS" (
                "ID", "ANSWERS_SHUFFLE", "COLUMN_COUNT", "CREATED_AT", "DEFAULT_SCORE_IF_CORRECT",
                "DEFAULT_SCORE_IF_EMPTY", "DEFAULT_SCORE_IF_INCORRECT", "DESIGNATION", "DOUBLE_SIDED",
                "DURATION", "ENABLE", "GROUP_ID", "QUESTION_SHUFFLE", "QUESTIONS", "SAME_SCORE",
                "START_DATE_TIME", "STATE", "TYPE", "UID"
            )
            KEY("ID")
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ? FORMAT JSON, ?, ?, ?, ?, ?)
            """;

    private final DatabaseManager db;
    private final ObjectMapper objectMapper;

    public JdbcEvaluationRepository(DatabaseManager db, ObjectMapper objectMapper) {
        this.db = db;
        this.objectMapper = objectMapper;
    }

    @Override
    public Evaluation save(Evaluation eval) {
        if (eval.getId() == null || eval.getId().isBlank()) {
            eval.setId(UUID.randomUUID().toString());
        }
        if (eval.getCreatedAt() == null) {
            eval.setCreatedAt(LocalDate.now());
        }
        if (eval.getState() == null) {
            eval.setState(EvaluationState.CONCEPTION);
        }

        String questionsJson;
        try {
            List<Question> qs = eval.getQuestions() != null ? eval.getQuestions() : List.of();
            questionsJson = objectMapper.writeValueAsString(qs);
        } catch (Exception e) {
            throw new DatabaseException("Impossible de sérialiser les questions en JSON", e);
        }

        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                ps.setString(1, eval.getId());
                ps.setBoolean(2, eval.isAnswersShuffle());
                ps.setInt(3, eval.getColumnCount());
                if (eval.getCreatedAt() != null) {
                    ps.setObject(4, eval.getCreatedAt());
                } else {
                    ps.setNull(4, Types.DATE);
                }
                ps.setDouble(5, eval.getDefaultScoreIfCorrect());
                ps.setDouble(6, eval.getDefaultScoreIfEmpty());
                ps.setDouble(7, eval.getDefaultScoreIfIncorrect());
                ps.setString(8, eval.getDesignation());
                ps.setBoolean(9, eval.isDoubleSided());
                if (eval.getDuration() != null) {
                    ps.setBigDecimal(10, BigDecimal.valueOf(eval.getDuration().toNanos()));
                } else {
                    ps.setNull(10, Types.NUMERIC);
                }
                ps.setBoolean(11, eval.isEnable());
                ps.setString(12, eval.getGroupId());
                ps.setBoolean(13, eval.isQuestionShuffle());
                ps.setString(14, questionsJson);
                ps.setBoolean(15, eval.isSameScore());
                if (eval.getStartDateTime() != null) {
                    ps.setObject(16, eval.getStartDateTime());
                } else {
                    ps.setNull(16, Types.TIMESTAMP);
                }
                ps.setString(17, eval.getState().name());
                ps.setString(18, eval.getType());
                ps.setString(19, eval.getUid());
                ps.executeUpdate();
            }
        });
        return eval;
    }

    @Override
    public Optional<Evaluation> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"EVALUATIONS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Evaluation> findAll() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"EVALUATIONS\"");
                 ResultSet rs = ps.executeQuery()) {
                return mapAll(rs);
            }
        });
    }

    @Override
    public void deleteById(String id) {
        if (id == null) {
            return;
        }
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"EVALUATIONS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public List<Evaluation> findByGroupId(String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"EVALUATIONS\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public List<Evaluation> findByGroupIdOrderByCreatedAtDesc(String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"EVALUATIONS\" WHERE \"GROUP_ID\" = ? ORDER BY \"CREATED_AT\" DESC")) {
                ps.setString(1, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public void deleteByGroupId(String groupId) {
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"EVALUATIONS\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                ps.executeUpdate();
            }
        });
    }

    private List<Evaluation> mapAll(ResultSet rs) throws SQLException {
        List<Evaluation> list = new ArrayList<>();
        while (rs.next()) {
            list.add(mapRow(rs));
        }
        return list;
    }

    private Evaluation mapRow(ResultSet rs) throws SQLException {
        Evaluation eval = new Evaluation();
        eval.setId(rs.getString("ID"));
        eval.setAnswersShuffle(rs.getBoolean("ANSWERS_SHUFFLE"));
        eval.setColumnCount(rs.getInt("COLUMN_COUNT"));
        eval.setCreatedAt(rs.getObject("CREATED_AT", LocalDate.class));
        eval.setDefaultScoreIfCorrect(rs.getDouble("DEFAULT_SCORE_IF_CORRECT"));
        eval.setDefaultScoreIfEmpty(rs.getDouble("DEFAULT_SCORE_IF_EMPTY"));
        eval.setDefaultScoreIfIncorrect(rs.getDouble("DEFAULT_SCORE_IF_INCORRECT"));
        eval.setDesignation(rs.getString("DESIGNATION"));
        eval.setDoubleSided(rs.getBoolean("DOUBLE_SIDED"));
        BigDecimal durationNanos = rs.getBigDecimal("DURATION");
        eval.setDuration(durationNanos != null ? Duration.ofNanos(durationNanos.longValueExact()) : null);
        eval.setEnable(rs.getBoolean("ENABLE"));
        eval.setGroupId(rs.getString("GROUP_ID"));
        eval.setQuestionShuffle(rs.getBoolean("QUESTION_SHUFFLE"));

        String questionsJson = DatabaseManager.readJsonColumn(rs, "QUESTIONS");
        if (questionsJson != null && !questionsJson.isBlank()) {
            try {
                List<Question> questions = objectMapper.readValue(questionsJson, QUESTIONS_LIST_TYPE);
                eval.setQuestions(questions != null ? new ArrayList<>(questions) : new ArrayList<>());
            } catch (Exception e) {
                throw new DatabaseException("Impossible de désérialiser les questions JSON pour l'évaluation " + eval.getId(), e);
            }
        } else {
            eval.setQuestions(new ArrayList<>());
        }

        eval.setSameScore(rs.getBoolean("SAME_SCORE"));
        eval.setStartDateTime(rs.getObject("START_DATE_TIME", LocalDateTime.class));
        String stateStr = rs.getString("STATE");
        eval.setState(stateStr != null ? EvaluationState.valueOf(stateStr) : EvaluationState.CONCEPTION);
        eval.setType(rs.getString("TYPE"));
        eval.setUid(rs.getString("UID"));
        return eval;
    }
}

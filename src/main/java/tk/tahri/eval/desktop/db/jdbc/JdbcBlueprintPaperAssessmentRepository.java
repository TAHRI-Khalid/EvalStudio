package tk.tahri.eval.desktop.db.jdbc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import tk.tahri.eval.desktop.db.DatabaseException;
import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.document.entities.blueprint.AssessmentStudent;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPage;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPaperAssessment;
import tk.tahri.eval.desktop.document.repositories.BlueprintPaperAssessmentRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class JdbcBlueprintPaperAssessmentRepository implements BlueprintPaperAssessmentRepository {

    private static final TypeReference<List<BlueprintPage>> PAGES_LIST_TYPE = new TypeReference<>() {};

    private static final String COLUMNS = """
            "ID", "BLUEPRINT_PAGES", "EVALUATION_ID", "GROUP_ID", "STUDENT"
            """;

    private static final String MERGE_SQL = """
            MERGE INTO "BLUEPRINT_PAPER_ASSESSMENTS" ("ID", "BLUEPRINT_PAGES", "EVALUATION_ID", "GROUP_ID", "STUDENT")
            KEY("ID")
            VALUES (?, ? FORMAT JSON, ?, ?, ? FORMAT JSON)
            """;

    private final DatabaseManager db;
    private final ObjectMapper objectMapper;

    public JdbcBlueprintPaperAssessmentRepository(DatabaseManager db, ObjectMapper objectMapper) {
        this.db = db;
        this.objectMapper = objectMapper;
    }

    @Override
    public BlueprintPaperAssessment save(BlueprintPaperAssessment assessment) {
        prepareForSave(assessment);
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                bindAssessment(ps, assessment);
                ps.executeUpdate();
            }
        });
        return assessment;
    }

    @Override
    public List<BlueprintPaperAssessment> saveAll(Iterable<BlueprintPaperAssessment> assessments) {
        List<BlueprintPaperAssessment> result = new ArrayList<>();
        db.inTransactionVoid(() -> db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                for (BlueprintPaperAssessment a : assessments) {
                    prepareForSave(a);
                    bindAssessment(ps, a);
                    ps.addBatch();
                    result.add(a);
                }
                ps.executeBatch();
            }
        }));
        return result;
    }

    private void prepareForSave(BlueprintPaperAssessment a) {
        if (a.getId() == null || a.getId().isBlank()) {
            a.setId(UUID.randomUUID().toString());
        }
    }

    private void bindAssessment(PreparedStatement ps, BlueprintPaperAssessment a) throws SQLException {
        ps.setString(1, a.getId());
        try {
            List<BlueprintPage> pages = a.getBlueprintPages() != null ? a.getBlueprintPages() : List.of();
            ps.setString(2, objectMapper.writeValueAsString(pages));
        } catch (Exception e) {
            throw new DatabaseException("Impossible de sérialiser blueprintPages en JSON", e);
        }
        ps.setString(3, a.getEvaluationId());
        ps.setString(4, a.getGroupId());
        if (a.getStudent() != null) {
            try {
                ps.setString(5, objectMapper.writeValueAsString(a.getStudent()));
            } catch (Exception e) {
                throw new DatabaseException("Impossible de sérialiser student en JSON", e);
            }
        } else {
            ps.setNull(5, Types.VARCHAR);
        }
    }

    @Override
    public Optional<BlueprintPaperAssessment> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<BlueprintPaperAssessment> findAll() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"BLUEPRINT_PAPER_ASSESSMENTS\"");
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
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public Optional<BlueprintPaperAssessment> findByIdAndGroupId(String id, String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"ID\" = ? AND \"GROUP_ID\" = ?")) {
                ps.setString(1, id);
                ps.setString(2, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<BlueprintPaperAssessment> findByGroupIdAndEvaluationId(String groupId, String evaluationId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"GROUP_ID\" = ? AND \"EVALUATION_ID\" = ?")) {
                ps.setString(1, groupId);
                ps.setString(2, evaluationId);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public long deleteByGroupIdAndEvaluationId(String groupId, String evaluationId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"GROUP_ID\" = ? AND \"EVALUATION_ID\" = ?")) {
                ps.setString(1, groupId);
                ps.setString(2, evaluationId);
                return (long) ps.executeUpdate();
            }
        });
    }

    @Override
    public long deleteByEvaluationId(String evaluationId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"EVALUATION_ID\" = ?")) {
                ps.setString(1, evaluationId);
                return (long) ps.executeUpdate();
            }
        });
    }

    @Override
    public long deleteByGroupId(String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"BLUEPRINT_PAPER_ASSESSMENTS\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                return (long) ps.executeUpdate();
            }
        });
    }

    private List<BlueprintPaperAssessment> mapAll(ResultSet rs) throws SQLException {
        List<BlueprintPaperAssessment> list = new ArrayList<>();
        while (rs.next()) {
            list.add(mapRow(rs));
        }
        return list;
    }

    private BlueprintPaperAssessment mapRow(ResultSet rs) throws SQLException {
        BlueprintPaperAssessment a = new BlueprintPaperAssessment();
        a.setId(rs.getString("ID"));
        a.setEvaluationId(rs.getString("EVALUATION_ID"));
        a.setGroupId(rs.getString("GROUP_ID"));

        String pagesJson = DatabaseManager.readJsonColumn(rs, "BLUEPRINT_PAGES");
        if (pagesJson != null && !pagesJson.isBlank()) {
            try {
                List<BlueprintPage> pages = objectMapper.readValue(pagesJson, PAGES_LIST_TYPE);
                a.setBlueprintPages(pages != null ? new ArrayList<>(pages) : new ArrayList<>());
            } catch (Exception e) {
                throw new DatabaseException("Impossible de désérialiser blueprintPages pour " + a.getId(), e);
            }
        } else {
            a.setBlueprintPages(new ArrayList<>());
        }

        String studentJson = DatabaseManager.readJsonColumn(rs, "STUDENT");
        if (studentJson != null && !studentJson.isBlank()) {
            try {
                a.setStudent(objectMapper.readValue(studentJson, AssessmentStudent.class));
            } catch (Exception e) {
                throw new DatabaseException("Impossible de désérialiser student pour " + a.getId(), e);
            }
        }
        return a;
    }
}

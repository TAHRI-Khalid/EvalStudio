package tk.tahri.eval.desktop.db.jdbc;

import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.document.entities.UncorrectedPage;
import tk.tahri.eval.desktop.document.entities.UncorrectedPageSource;
import tk.tahri.eval.desktop.document.repositories.UncorrectedPageRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class JdbcUncorrectedPageRepository implements UncorrectedPageRepository {

    private static final String COLUMNS = """
            "ID", "EVALUATION_ID", "FILENAME", "GROUP_ID", "SOURCE"
            """;

    private static final String MERGE_SQL = """
            MERGE INTO "UNCORRECTED_PAGES" ("ID", "EVALUATION_ID", "FILENAME", "GROUP_ID", "SOURCE")
            KEY("ID")
            VALUES (?, ?, ?, ?, ?)
            """;

    private final DatabaseManager db;

    public JdbcUncorrectedPageRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public UncorrectedPage save(UncorrectedPage page) {
        if (page.getId() == null || page.getId().isBlank()) {
            page.setId(UUID.randomUUID().toString());
        }
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                ps.setString(1, page.getId());
                ps.setString(2, page.getEvaluationId());
                ps.setString(3, page.getFilename());
                ps.setString(4, page.getGroupId());
                if (page.getSource() != null) {
                    ps.setString(5, page.getSource().name());
                } else {
                    ps.setNull(5, Types.VARCHAR);
                }
                ps.executeUpdate();
            }
        });
        return page;
    }

    @Override
    public Optional<UncorrectedPage> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"UNCORRECTED_PAGES\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<UncorrectedPage> findAll() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"UNCORRECTED_PAGES\"");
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
                    "DELETE FROM \"UNCORRECTED_PAGES\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public List<UncorrectedPage> findByEvaluationId(String evaluationId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"UNCORRECTED_PAGES\" WHERE \"EVALUATION_ID\" = ?")) {
                ps.setString(1, evaluationId);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public long deleteByEvaluationId(String evaluationId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"UNCORRECTED_PAGES\" WHERE \"EVALUATION_ID\" = ?")) {
                ps.setString(1, evaluationId);
                return (long) ps.executeUpdate();
            }
        });
    }

    @Override
    public long deleteByGroupId(String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM \"UNCORRECTED_PAGES\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                return (long) ps.executeUpdate();
            }
        });
    }

    private List<UncorrectedPage> mapAll(ResultSet rs) throws SQLException {
        List<UncorrectedPage> list = new ArrayList<>();
        while (rs.next()) {
            list.add(mapRow(rs));
        }
        return list;
    }

    private UncorrectedPage mapRow(ResultSet rs) throws SQLException {
        UncorrectedPage page = new UncorrectedPage();
        page.setId(rs.getString("ID"));
        page.setEvaluationId(rs.getString("EVALUATION_ID"));
        page.setFilename(rs.getString("FILENAME"));
        page.setGroupId(rs.getString("GROUP_ID"));
        String sourceStr = rs.getString("SOURCE");
        page.setSource(sourceStr != null ? UncorrectedPageSource.valueOf(sourceStr) : null);
        return page;
    }
}

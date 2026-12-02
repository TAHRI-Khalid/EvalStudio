package tk.tahri.eval.desktop.db.jdbc;

import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.model.Group;
import tk.tahri.eval.desktop.repository.GroupRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class JdbcGroupRepository implements GroupRepository {

    private static final String COLUMNS = """
            "ID", "CREATED_AT", "ETABLISSEMENT", "LOGO_URL", "NAME", "SECTION", "THEME", "ACADEMIC_YEAR"
            """;

    private static final String MERGE_SQL = """
            MERGE INTO "groups" ("ID", "CREATED_AT", "ETABLISSEMENT", "LOGO_URL", "NAME", "SECTION", "THEME", "ACADEMIC_YEAR")
            KEY("ID")
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final DatabaseManager db;

    public JdbcGroupRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Group save(Group group) {
        if (group.getId() == null || group.getId().isBlank()) {
            group.setId(UUID.randomUUID().toString());
        }
        if (group.getCreatedAt() == null) {
            group.setCreatedAt(Instant.now());
        }
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                ps.setString(1, group.getId());
                if (group.getCreatedAt() != null) {
                    ps.setObject(2, OffsetDateTime.ofInstant(group.getCreatedAt(), ZoneOffset.UTC));
                } else {
                    ps.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
                }
                ps.setString(3, group.getEtablissement());
                ps.setString(4, group.getLogoUrl());
                ps.setString(5, group.getName());
                ps.setString(6, group.getSection());
                ps.setString(7, group.getTheme());
                ps.setString(8, group.getYear());
                ps.executeUpdate();
            }
        });
        return group;
    }

    @Override
    public Optional<Group> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"groups\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Group> findAll() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"groups\"");
                 ResultSet rs = ps.executeQuery()) {
                return mapAll(rs);
            }
        });
    }

    @Override
    public List<Group> findAllByOrderByCreatedAtDesc() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"groups\" ORDER BY \"CREATED_AT\" DESC");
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
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"groups\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public long count() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM \"groups\"");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    private List<Group> mapAll(ResultSet rs) throws SQLException {
        List<Group> list = new ArrayList<>();
        while (rs.next()) {
            list.add(mapRow(rs));
        }
        return list;
    }

    private Group mapRow(ResultSet rs) throws SQLException {
        OffsetDateTime odt = rs.getObject("CREATED_AT", OffsetDateTime.class);
        Group g = new Group();
        g.setId(rs.getString("ID"));
        g.setCreatedAt(odt != null ? odt.toInstant() : null);
        g.setEtablissement(rs.getString("ETABLISSEMENT"));
        g.setLogoUrl(rs.getString("LOGO_URL"));
        g.setName(rs.getString("NAME"));
        g.setSection(rs.getString("SECTION"));
        g.setTheme(rs.getString("THEME"));
        g.setYear(rs.getString("ACADEMIC_YEAR"));
        return g;
    }
}

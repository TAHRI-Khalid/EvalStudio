package tk.tahri.eval.desktop.db.jdbc;

import tk.tahri.eval.desktop.db.DatabaseManager;
import tk.tahri.eval.desktop.model.Enrollment;
import tk.tahri.eval.desktop.model.GroupRole;
import tk.tahri.eval.desktop.repository.EnrollmentRepository;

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

public class JdbcEnrollmentRepository implements EnrollmentRepository {

    private static final String COLUMNS = """
            "ID", "ENABLE", "ENROLLED_AT", "FIRST_NAME", "GROUP_ID", "LAST_NAME", "MATRICULATION", "ROLE", "UID"
            """;

    private static final String MERGE_SQL = """
            MERGE INTO "ENROLLMENTS" ("ID", "ENABLE", "ENROLLED_AT", "FIRST_NAME", "GROUP_ID", "LAST_NAME", "MATRICULATION", "ROLE", "UID")
            KEY("ID")
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final DatabaseManager db;

    public JdbcEnrollmentRepository(DatabaseManager db) {
        this.db = db;
    }

    @Override
    public Enrollment save(Enrollment enrollment) {
        prepareForSave(enrollment);
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                bindEnrollment(ps, enrollment);
                ps.executeUpdate();
            }
        });
        return enrollment;
    }

    @Override
    public List<Enrollment> saveAll(Iterable<Enrollment> enrollments) {
        List<Enrollment> result = new ArrayList<>();
        db.inTransactionVoid(() -> db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(MERGE_SQL)) {
                for (Enrollment e : enrollments) {
                    prepareForSave(e);
                    bindEnrollment(ps, e);
                    ps.addBatch();
                    result.add(e);
                }
                ps.executeBatch();
            }
        }));
        return result;
    }

    private void prepareForSave(Enrollment e) {
        if (e.getId() == null || e.getId().isBlank()) {
            e.setId(UUID.randomUUID().toString());
        }
        if (e.getEnrolledAt() == null) {
            e.setEnrolledAt(Instant.now());
        }
        if (e.getRole() == null) {
            e.setRole(GroupRole.STUDENT);
        }
    }

    private void bindEnrollment(PreparedStatement ps, Enrollment e) throws SQLException {
        ps.setString(1, e.getId());
        ps.setBoolean(2, e.isEnable());
        if (e.getEnrolledAt() != null) {
            ps.setObject(3, OffsetDateTime.ofInstant(e.getEnrolledAt(), ZoneOffset.UTC));
        } else {
            ps.setNull(3, Types.TIMESTAMP_WITH_TIMEZONE);
        }
        ps.setString(4, e.getFirstName());
        ps.setString(5, e.getGroupId());
        ps.setString(6, e.getLastName());
        ps.setString(7, e.getMatriculation());
        if (e.getRole() != null) {
            ps.setString(8, e.getRole().name());
        } else {
            ps.setNull(8, Types.VARCHAR);
        }
        ps.setString(9, e.getUid());
    }

    @Override
    public Optional<Enrollment> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"ENROLLMENTS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Enrollment> findAll() {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"ENROLLMENTS\"");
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
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"ENROLLMENTS\" WHERE \"ID\" = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public List<Enrollment> findByGroupId(String groupId) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT " + COLUMNS + " FROM \"ENROLLMENTS\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public List<Enrollment> findByGroupIdAndRole(String groupId, GroupRole role) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"ENROLLMENTS\" WHERE \"GROUP_ID\" = ? AND \"ROLE\" = ?")) {
                ps.setString(1, groupId);
                ps.setString(2, role.name());
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public List<Enrollment> findByGroupIdAndRoleAndEnableTrueOrderByLastNameAsc(String groupId, GroupRole role) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"ENROLLMENTS\" WHERE \"GROUP_ID\" = ? AND \"ROLE\" = ? AND \"ENABLE\" = TRUE ORDER BY \"LAST_NAME\" ASC")) {
                ps.setString(1, groupId);
                ps.setString(2, role.name());
                try (ResultSet rs = ps.executeQuery()) {
                    return mapAll(rs);
                }
            }
        });
    }

    @Override
    public void deleteByGroupId(String groupId) {
        db.withConnectionVoid(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"ENROLLMENTS\" WHERE \"GROUP_ID\" = ?")) {
                ps.setString(1, groupId);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public Optional<Enrollment> findByGroupIdAndMatriculation(String groupId, String matriculation) {
        return db.withConnection(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + COLUMNS + " FROM \"ENROLLMENTS\" WHERE \"GROUP_ID\" = ? AND \"MATRICULATION\" = ?")) {
                ps.setString(1, groupId);
                ps.setString(2, matriculation);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                }
            }
        });
    }

    private List<Enrollment> mapAll(ResultSet rs) throws SQLException {
        List<Enrollment> list = new ArrayList<>();
        while (rs.next()) {
            list.add(mapRow(rs));
        }
        return list;
    }

    private Enrollment mapRow(ResultSet rs) throws SQLException {
        Enrollment e = new Enrollment();
        e.setId(rs.getString("ID"));
        e.setEnable(rs.getBoolean("ENABLE"));
        OffsetDateTime odt = rs.getObject("ENROLLED_AT", OffsetDateTime.class);
        e.setEnrolledAt(odt != null ? odt.toInstant() : null);
        e.setFirstName(rs.getString("FIRST_NAME"));
        e.setGroupId(rs.getString("GROUP_ID"));
        e.setLastName(rs.getString("LAST_NAME"));
        e.setMatriculation(rs.getString("MATRICULATION"));
        String roleStr = rs.getString("ROLE");
        e.setRole(roleStr != null ? GroupRole.valueOf(roleStr) : GroupRole.STUDENT);
        e.setUid(rs.getString("UID"));
        return e;
    }
}

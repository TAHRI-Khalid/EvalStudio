package tk.tahri.eval.desktop.repository;

import tk.tahri.eval.desktop.model.Enrollment;
import tk.tahri.eval.desktop.model.GroupRole;

import java.util.List;
import java.util.Optional;

public interface EnrollmentRepository {

    Enrollment save(Enrollment enrollment);

    List<Enrollment> saveAll(Iterable<Enrollment> enrollments);

    Optional<Enrollment> findById(String id);

    List<Enrollment> findAll();

    void deleteById(String id);

    List<Enrollment> findByGroupId(String groupId);

    List<Enrollment> findByGroupIdAndRole(String groupId, GroupRole role);

    List<Enrollment> findByGroupIdAndRoleAndEnableTrueOrderByLastNameAsc(String groupId, GroupRole role);

    void deleteByGroupId(String groupId);

    Optional<Enrollment> findByGroupIdAndMatriculation(String groupId, String matriculation);
}

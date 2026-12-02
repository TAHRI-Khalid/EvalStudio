package tk.tahri.eval.desktop.repository;

import tk.tahri.eval.desktop.model.Group;

import java.util.List;
import java.util.Optional;

public interface GroupRepository {
    Group save(Group group);
    Optional<Group> findById(String id);
    List<Group> findAll();
    List<Group> findAllByOrderByCreatedAtDesc();
    void deleteById(String id);
    long count();
}

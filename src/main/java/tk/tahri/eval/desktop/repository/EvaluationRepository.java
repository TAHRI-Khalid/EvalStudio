package tk.tahri.eval.desktop.repository;

import tk.tahri.eval.desktop.model.Evaluation;

import java.util.List;
import java.util.Optional;

public interface EvaluationRepository {

    Evaluation save(Evaluation evaluation);

    Optional<Evaluation> findById(String id);

    List<Evaluation> findAll();

    void deleteById(String id);

    List<Evaluation> findByGroupId(String groupId);

    List<Evaluation> findByGroupIdOrderByCreatedAtDesc(String groupId);

    void deleteByGroupId(String groupId);
}

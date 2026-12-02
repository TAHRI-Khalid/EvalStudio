package tk.tahri.eval.desktop.document.repositories;

import tk.tahri.eval.desktop.document.entities.UncorrectedPage;

import java.util.List;
import java.util.Optional;

public interface UncorrectedPageRepository {

    UncorrectedPage save(UncorrectedPage page);

    Optional<UncorrectedPage> findById(String id);

    List<UncorrectedPage> findAll();

    void deleteById(String id);

    List<UncorrectedPage> findByEvaluationId(String evaluationId);

    long deleteByEvaluationId(String evaluationId);

    long deleteByGroupId(String groupId);
}

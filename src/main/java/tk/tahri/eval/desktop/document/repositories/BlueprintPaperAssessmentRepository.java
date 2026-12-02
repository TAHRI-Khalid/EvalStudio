package tk.tahri.eval.desktop.document.repositories;

import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPaperAssessment;

import java.util.List;
import java.util.Optional;

public interface BlueprintPaperAssessmentRepository {

    BlueprintPaperAssessment save(BlueprintPaperAssessment assessment);

    List<BlueprintPaperAssessment> saveAll(Iterable<BlueprintPaperAssessment> assessments);

    Optional<BlueprintPaperAssessment> findById(String id);

    List<BlueprintPaperAssessment> findAll();

    void deleteById(String id);

    Optional<BlueprintPaperAssessment> findByIdAndGroupId(String id, String groupId);

    List<BlueprintPaperAssessment> findByGroupIdAndEvaluationId(String groupId, String evaluationId);

    long deleteByGroupIdAndEvaluationId(String groupId, String evaluationId);

    long deleteByEvaluationId(String evaluationId);

    long deleteByGroupId(String groupId);
}

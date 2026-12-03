package tk.tahri.eval.desktop.document.services;

import tk.tahri.eval.desktop.document.entities.UncorrectedPage;
import tk.tahri.eval.desktop.document.repositories.UncorrectedPageRepository;

public class UncorrectedPageService {

    private final UncorrectedPageRepository uncorrectedPageRepository;

    public UncorrectedPageService(UncorrectedPageRepository uncorrectedPageRepository) {
        this.uncorrectedPageRepository = uncorrectedPageRepository;
    }

    public UncorrectedPage save(UncorrectedPage uncorrectedPage) {
        return uncorrectedPageRepository.save(uncorrectedPage);
    }

    public void deleteByEvaluationId(String evaluationId) {
        uncorrectedPageRepository.deleteByEvaluationId(evaluationId);
    }
}

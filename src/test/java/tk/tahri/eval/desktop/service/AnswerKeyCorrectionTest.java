package tk.tahri.eval.desktop.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tk.tahri.eval.desktop.document.dto.QuestionStatistics;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintAnswer;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPage;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPaperAssessment;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintQuestion;
import tk.tahri.eval.desktop.document.entities.blueprint.QuestionState;
import tk.tahri.eval.desktop.document.repositories.BlueprintPaperAssessmentRepository;
import tk.tahri.eval.desktop.document.repositories.UncorrectedPageRepository;
import tk.tahri.eval.desktop.document.services.GradeService;
import tk.tahri.eval.desktop.exception.InvalidEvaluationStateException;
import tk.tahri.eval.desktop.exception.NotFoundException;
import tk.tahri.eval.desktop.model.Answer;
import tk.tahri.eval.desktop.model.Evaluation;
import tk.tahri.eval.desktop.model.EvaluationState;
import tk.tahri.eval.desktop.model.Question;
import tk.tahri.eval.desktop.repository.EvaluationRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AnswerKeyCorrectionTest {

    @Mock
    private EvaluationRepository evaluationRepository;

    @Mock
    private BlueprintPaperAssessmentRepository blueprintPaperAssessmentRepository;

    @Mock
    private UncorrectedPageRepository uncorrectedPageRepository;

    private EvaluationService evaluationService;
    private GradeService gradeService;

    @BeforeEach
    void setUp() {
        evaluationService = new EvaluationService(
                evaluationRepository,
                blueprintPaperAssessmentRepository,
                uncorrectedPageRepository
        );
        gradeService = new GradeService(evaluationRepository, blueprintPaperAssessmentRepository);
    }

    @Test
    void testUpdateAnswerKeyAfterPrintRecalculatesScannedCopiesAndStatistics() {
        String groupId = "grp-1";
        String evalId = "eval-1";
        String qId = "q-1";

        // Au départ, l'enseignant s'est trompé : il a coché a1 ("3") au lieu de a2 ("4")
        Answer a1 = new Answer("a-1", "3", true);
        Answer a2 = new Answer("a-2", "4", false);
        Answer a3 = new Answer("a-3", "5", false);
        Question q = new Question(qId, "2 + 2 = ?", null, false, 2.0, 0.0, -0.5, List.of(a1, a2, a3));

        Evaluation eval = new Evaluation();
        eval.setId(evalId);
        eval.setGroupId(groupId);
        eval.setState(EvaluationState.ARCHIVED);
        eval.setSameScore(true);
        eval.setDefaultScoreIfCorrect(2.0);
        eval.setDefaultScoreIfEmpty(0.0);
        eval.setDefaultScoreIfIncorrect(-0.5);
        eval.setQuestions(List.of(q));

        // Étudiant 1 : avait coché "4" (a-2) -> était INCORRECT, doit devenir CORRECT (+2.0)
        BlueprintPaperAssessment copy1 = createCopy("bp-1", "page-1", q, true, false, true, false);
        // Étudiant 2 : avait coché "3" (a-1) -> était CORRECT, doit devenir INCORRECT (-0.5)
        BlueprintPaperAssessment copy2 = createCopy("bp-2", "page-2", q, true, true, false, false);
        // Étudiant 3 : n'avait rien coché -> était EMPTY, doit rester EMPTY (0.0)
        BlueprintPaperAssessment copy3 = createCopy("bp-3", "page-3", q, true, false, false, false);

        when(evaluationRepository.findById(evalId)).thenReturn(Optional.of(eval));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(blueprintPaperAssessmentRepository.findByGroupIdAndEvaluationId(groupId, evalId))
                .thenReturn(List.of(copy1, copy2, copy3));

        // Correction : a-1 devient false, a-2 devient true
        EvaluationService.AnswerKeyUpdateResult result = evaluationService.updateAnswerKeyAfterPrint(
                evalId, qId, Map.of("a-1", false, "a-2", true, "a-3", false)
        );

        assertEquals(3, result.totalCopies());
        assertEquals(3, result.recalculatedCopies());
        assertEquals(2, result.changedScoresCount());
        assertEquals(3, result.impactedPageIds().size());
        assertTrue(result.impactedPageIds().containsAll(List.of("page-1", "page-2", "page-3")));

        // Vérification sur l'évaluation mise à jour
        Question updatedQ = result.updatedQuestion();
        assertFalse(updatedQ.multipleChoice());
        assertFalse(updatedQ.answers().get(0).correct());
        assertTrue(updatedQ.answers().get(1).correct());
        assertFalse(updatedQ.answers().get(2).correct());

        // Vérification des états recalculés sur chaque copie
        assertEquals(QuestionState.CORRECT, copy1.blueprintPages.getFirst().blueprintQuestions.getFirst().state);
        assertEquals(QuestionState.INCORRECT, copy2.blueprintPages.getFirst().blueprintQuestions.getFirst().state);
        assertEquals(QuestionState.EMPTY, copy3.blueprintPages.getFirst().blueprintQuestions.getFirst().state);

        // Vérification des statistiques recalculées via GradeService
        List<QuestionStatistics> stats = gradeService.computeQuestionStatistics(
                result.updatedEvaluation(), List.of(copy1, copy2, copy3)
        );
        assertEquals(1, stats.size());
        assertEquals(1, stats.getFirst().correctCount());
        assertEquals(1, stats.getFirst().emptyCount());
        assertEquals(1, stats.getFirst().incorrectCount());
        assertEquals(33.33, stats.getFirst().successRate(), 0.01);

        verify(blueprintPaperAssessmentRepository, times(1)).saveAll(any());
    }

    @Test
    void testUpdateAnswerKeyOnPrintedUnscannedEvaluationPropagatesWithoutMarkingCorrected() {
        String groupId = "grp-1";
        String evalId = "eval-printed";
        String qId = "q-1";

        Answer a1 = new Answer("a-1", "Faux", true);
        Answer a2 = new Answer("a-2", "Vrai", false);
        Question q = new Question(qId, "Question test", null, false, 1.0, 0.0, 0.0, List.of(a1, a2));

        Evaluation eval = new Evaluation();
        eval.setId(evalId);
        eval.setGroupId(groupId);
        eval.setState(EvaluationState.PRINTED);
        eval.setQuestions(List.of(q));

        BlueprintPaperAssessment unscannedCopy = createCopy("bp-1", "page-1", q, false, false, false, false);

        when(evaluationRepository.findById(evalId)).thenReturn(Optional.of(eval));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(blueprintPaperAssessmentRepository.findByGroupIdAndEvaluationId(groupId, evalId))
                .thenReturn(List.of(unscannedCopy));

        EvaluationService.AnswerKeyUpdateResult result = evaluationService.updateAnswerKeyAfterPrint(
                evalId, qId, Map.of("a-1", true, "a-2", true)
        );

        assertEquals(1, result.totalCopies());
        assertEquals(0, result.recalculatedCopies());
        assertEquals(0, result.changedScoresCount());
        assertTrue(result.impactedPageIds().isEmpty());
        assertTrue(result.updatedQuestion().multipleChoice());

        BlueprintQuestion bq = unscannedCopy.blueprintPages.getFirst().blueprintQuestions.getFirst();
        assertFalse(bq.corrected);
        assertTrue(bq.blueprintAnswers.get(0).correct);
        assertTrue(bq.blueprintAnswers.get(1).correct);
    }

    @Test
    void testUpdateAnswerKeyValidationGuards() {
        String evalId = "eval-guard";
        Answer a1 = new Answer("a-1", "A", true);
        Answer a2 = new Answer("a-2", "B", false);
        Question q = new Question("q-1", "Q", null, false, 1.0, 0.0, 0.0, List.of(a1, a2));

        Evaluation eval = new Evaluation();
        eval.setId(evalId);
        eval.setGroupId("grp-1");
        eval.setState(EvaluationState.CONCEPTION);
        eval.setQuestions(List.of(q));

        when(evaluationRepository.findById(evalId)).thenReturn(Optional.of(eval));

        // Mode CONCEPTION refusé
        assertThrows(InvalidEvaluationStateException.class, () ->
                evaluationService.updateAnswerKeyAfterPrint(evalId, "q-1", Map.of("a-1", false, "a-2", true))
        );

        // Passer en ARCHIVED : aucune bonne réponse cochée -> refusé
        eval.setState(EvaluationState.ARCHIVED);
        assertThrows(IllegalArgumentException.class, () ->
                evaluationService.updateAnswerKeyAfterPrint(evalId, "q-1", Map.of("a-1", false, "a-2", false))
        );

        // Question introuvable -> refusé
        assertThrows(NotFoundException.class, () ->
                evaluationService.updateAnswerKeyAfterPrint(evalId, "q-inconnue", Map.of("a-1", true))
        );
    }

    private BlueprintPaperAssessment createCopy(String assessmentId,
                                                String pageId,
                                                Question q,
                                                boolean corrected,
                                                boolean resp1,
                                                boolean resp2,
                                                boolean resp3) {
        BlueprintPaperAssessment assessment = new BlueprintPaperAssessment();
        assessment.setId(assessmentId);
        BlueprintPage page = new BlueprintPage(1);
        page.id = pageId;
        page.corrected = corrected;

        BlueprintQuestion bq = new BlueprintQuestion(q, 1);
        boolean[] responses = {resp1, resp2, resp3};
        for (int i = 0; i < q.answers().size(); i++) {
            BlueprintAnswer ba = new BlueprintAnswer(q.answers().get(i));
            ba.response = responses[i];
            bq.blueprintAnswers.add(ba);
        }
        if (corrected) {
            bq.markAsCorrectedAndSetQuestionState();
        }
        page.blueprintQuestions.add(bq);
        assessment.blueprintPages.add(page);
        return assessment;
    }
}

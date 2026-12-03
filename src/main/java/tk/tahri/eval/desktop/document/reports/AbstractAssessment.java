package tk.tahri.eval.desktop.document.reports;

import tk.tahri.eval.desktop.document.SharedAssessmentData;
import tk.tahri.eval.desktop.document.entities.blueprint.AssessmentStudent;
import tk.tahri.eval.desktop.document.entities.blueprint.BlueprintPaperAssessment;
import tk.tahri.eval.desktop.model.Answer;
import tk.tahri.eval.desktop.model.Question;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Socle scellé partagé entre les générateurs d'épreuves 1 colonne et 2 colonnes.
 */
public abstract sealed class AbstractAssessment permits OneColumnAssessment, TwoColumnAssessment {

    protected final SharedAssessmentData sharedData;
    protected final AssessmentStudent student;
    protected final BlueprintPaperAssessment blueprintAssessment;

    protected AbstractAssessment(SharedAssessmentData sharedData, AssessmentStudent student) {
        this.sharedData = sharedData;
        this.student = student;
        this.blueprintAssessment = new BlueprintPaperAssessment(sharedData.evaluation, student);
    }

    public abstract void addPagesToDocument() throws IOException;

    protected List<Question> prepareQuestions() {
        List<Question> questions = new ArrayList<>(sharedData.evaluation.questions());
        if (sharedData.evaluation.questionShuffle()) {
            Collections.shuffle(questions);
        }
        if (sharedData.evaluation.answersShuffle()) {
            questions = questions.stream().map(AbstractAssessment::shuffled).toList();
        }
        return questions;
    }

    protected void finalizeAssessmentPages(int pageNumber) throws IOException {
        String barcodeId = sharedData.draft ? UUID.randomUUID().toString() : this.blueprintAssessment.getId();
        sharedData.addPageNumbersAndBarcode(pageNumber, barcodeId);

        if (this.sharedData.evaluation.doubleSided() && pageNumber % 2 != 0) {
            try (var blankPageCanvas = sharedData.addPageToTheDocument(false, false)) {
                // Page blanche verso pour impression recto/verso
            }
        }
    }

    private static Question shuffled(Question question) {
        List<Answer> answers = new ArrayList<>(question.answers());
        Collections.shuffle(answers);
        return new Question(
                question.id(), question.content(), question.imagePath(), question.multipleChoice(),
                question.scoreIfCorrect(), question.scoreIfEmpty(), question.scoreIfIncorrect(), answers
        );
    }

    public BlueprintPaperAssessment getBlueprintAssessment() {
        return this.blueprintAssessment;
    }
}

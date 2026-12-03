package tk.tahri.eval.desktop.document.reports;

import tk.tahri.eval.desktop.document.Place;
import tk.tahri.eval.desktop.document.SharedAssessmentData;
import tk.tahri.eval.desktop.document.entities.Setting;
import tk.tahri.eval.desktop.document.entities.blueprint.AssessmentStudent;

import java.io.IOException;

public final class OneColumnAssessment extends AbstractAssessment {

    public OneColumnAssessment(SharedAssessmentData sharedAssessmentData, AssessmentStudent student) {
        super(sharedAssessmentData, student);
    }

    @Override
    public void addPagesToDocument() throws IOException {
        final float xOffset = Setting.margin;
        float yOffset = sharedData.pdRectangle.getHeight() - Setting.margin;
        final float width = sharedData.pdRectangle.getWidth() - 2 * Setting.margin;
        int pageNumber = 1;

        var questions = prepareQuestions();

        var canvas = sharedData.addPageToTheDocument(true, sharedData.draft);
        try {
            this.blueprintAssessment.addBluePage();

            yOffset -= sharedData.drawFirstPageHeader(canvas, student);
            yOffset -= Setting.lineSpacing * 0.5f;

            for (int questionNumber = 0; questionNumber < questions.size(); questionNumber++) {
                var question = questions.get(questionNumber);

                var questionPlace = new Place(xOffset, yOffset, width);
                var questionHeight = sharedData.getQuestionHeight(canvas, questionNumber + 1, question, questionPlace);

                if (yOffset - questionHeight - 16 < Setting.margin) {
                    canvas.close();
                    canvas = sharedData.addPageToTheDocument(true, sharedData.draft);
                    this.blueprintAssessment.addBluePage();
                    pageNumber++;
                    yOffset = sharedData.pdRectangle.getHeight() - Setting.margin;
                    yOffset -= sharedData.drawOtherPagesHeader(canvas, student);
                    questionPlace = new Place(xOffset, yOffset, width);
                }

                var blueprintQuestion = sharedData.drawQuestion(canvas, questionNumber + 1, question, questionPlace);
                this.blueprintAssessment.addBlueQuestion(blueprintQuestion);
                yOffset -= questionHeight;
                yOffset -= Setting.lineSpacing * 0.5f;
            }
        } finally {
            canvas.close();
        }

        finalizeAssessmentPages(pageNumber);
    }
}

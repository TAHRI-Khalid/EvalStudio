package tk.tahri.eval.desktop.document.entities.blueprint;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tk.tahri.eval.desktop.model.Question;

import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class BlueprintQuestion {
    public String id;
    public Integer number;
    public String content;
    public String imagePath;
    public double scoreIfCorrect;
    public double scoreIfEmpty;
    public double scoreIfIncorrect;
    public boolean corrected = false;
    public QuestionState state = QuestionState.EMPTY;
    public List<BlueprintAnswer> blueprintAnswers = new ArrayList<>();

    public BlueprintQuestion() {
    }

    public BlueprintQuestion(Question question, int questionNumber) {
        this.id = question.id();
        this.number = questionNumber;
        this.content = question.content();
        this.imagePath = question.imagePath();
        this.scoreIfCorrect = question.scoreIfCorrect();
        this.scoreIfEmpty = question.scoreIfEmpty();
        this.scoreIfIncorrect = question.scoreIfIncorrect();
        this.state = QuestionState.EMPTY;
    }

    @JsonIgnore
    public double getScore() {
        return switch (state) {
            case CORRECT -> this.scoreIfCorrect;
            case INCORRECT -> this.scoreIfIncorrect;
            case null, default -> this.scoreIfEmpty;
        };
    }

    public void markAsCorrectedAndSetQuestionState() {
        this.corrected = true;
        boolean hasAnyResponse = this.blueprintAnswers.stream().anyMatch(a -> a.response);
        if (!hasAnyResponse) {
            this.state = QuestionState.EMPTY;
            return;
        }
        boolean allMatch = this.blueprintAnswers.stream().allMatch(a -> a.correct == a.response);
        this.state = allMatch ? QuestionState.CORRECT : QuestionState.INCORRECT;
    }
}

package tk.tahri.eval.desktop.exception;

public final class MeasureOrDrawQuestionException extends PdfGenerationException {
    public MeasureOrDrawQuestionException(Throwable cause) {
        super("Failed to measure or draw question", cause);
    }
}

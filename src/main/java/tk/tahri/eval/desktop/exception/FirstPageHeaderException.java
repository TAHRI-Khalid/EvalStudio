package tk.tahri.eval.desktop.exception;

public final class FirstPageHeaderException extends PdfGenerationException {
    public FirstPageHeaderException(Throwable cause) {
        super("Failed to draw first page header", cause);
    }
}

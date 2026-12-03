package tk.tahri.eval.desktop.exception;

public final class AddPageToDocumentException extends PdfGenerationException {
    public AddPageToDocumentException(Throwable cause) {
        super("Failed to add page to PDF document", cause);
    }
}

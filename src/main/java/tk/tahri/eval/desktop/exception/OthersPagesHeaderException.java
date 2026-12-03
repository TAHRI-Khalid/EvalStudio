package tk.tahri.eval.desktop.exception;

public final class OthersPagesHeaderException extends PdfGenerationException {
    public OthersPagesHeaderException(Throwable cause) {
        super("Failed to draw other pages header", cause);
    }
}

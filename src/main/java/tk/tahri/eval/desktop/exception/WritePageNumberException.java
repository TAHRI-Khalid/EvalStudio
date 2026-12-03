package tk.tahri.eval.desktop.exception;

public final class WritePageNumberException extends PdfGenerationException {
    public WritePageNumberException(String barcode, Throwable cause) {
        super("Failed to write page number for barcode: " + barcode, cause);
    }
}

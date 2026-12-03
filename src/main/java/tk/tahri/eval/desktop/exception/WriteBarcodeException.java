package tk.tahri.eval.desktop.exception;

public final class WriteBarcodeException extends PdfGenerationException {
    public WriteBarcodeException(String barcode, Throwable cause) {
        super("Failed to write barcode: " + barcode, cause);
    }
}

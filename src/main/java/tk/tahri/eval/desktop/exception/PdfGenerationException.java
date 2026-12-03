package tk.tahri.eval.desktop.exception;

/**
 * Classe de base scellée pour toutes les erreurs de génération PDF.
 */
public sealed class PdfGenerationException extends RuntimeException
        permits AddPageToDocumentException,
                FirstPageHeaderException,
                MeasureOrDrawQuestionException,
                OthersPagesHeaderException,
                WriteBarcodeException,
                WritePageNumberException {

    protected PdfGenerationException(String message) {
        super(message);
    }

    protected PdfGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}

package tk.tahri.eval.desktop.db;

/**
 * Exception runtime dédiée aux erreurs de persistance JDBC.
 */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}

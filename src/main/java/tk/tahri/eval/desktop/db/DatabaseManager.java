package tk.tahri.eval.desktop.db;

import org.h2.jdbcx.JdbcConnectionPool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.config.AppPaths;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Gestionnaire JDBC léger pour la base de données locale H2.
 * Remplace Spring Data JPA / Hibernate tout en conservant la compatibilité complète
 * avec le schéma existant, le pool de connexions, les transactions et BackupService.
 */
public class DatabaseManager implements DataSource, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);

    private final JdbcConnectionPool pool;
    private final ScopedValue<Connection> txConnection = ScopedValue.newInstance();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T t) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer<T> {
        void accept(T t) throws SQLException;
    }

    public static DatabaseManager forDefaultFileDatabase() {
        String dbPath = AppPaths.getDataDir().resolve("evaldb").toAbsolutePath().normalize().toString();
        String url = "jdbc:h2:file:" + dbPath + ";DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE";
        return new DatabaseManager(url, "sa", "");
    }

    public static DatabaseManager forInMemoryDatabase(String name) {
        String url = "jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1";
        return new DatabaseManager(url, "sa", "");
    }

    public DatabaseManager(String jdbcUrl, String user, String password) {
        this.pool = JdbcConnectionPool.create(jdbcUrl, user, password);
        this.pool.setMaxConnections(16);
        try {
            SchemaInitializer.initialize(this);
        } catch (Throwable ex) {
            this.pool.dispose();
            throw ex;
        }
        log.info("Base de données H2 initialisée ({})", jdbcUrl);
    }

    /**
     * Exécute un travail JDBC en réutilisant la connexion transactionnelle courante si présente,
     * sinon en empruntant une connexion du pool et en la libérant automatiquement.
     */
    public <R> R withConnection(SqlFunction<Connection, R> work) {
        if (txConnection.isBound()) {
            try {
                return work.apply(txConnection.get());
            } catch (SQLException e) {
                throw new DatabaseException("Erreur SQL : " + e.getMessage(), e);
            }
        }

        try (Connection conn = pool.getConnection()) {
            return work.apply(conn);
        } catch (SQLException e) {
            throw new DatabaseException("Erreur SQL : " + e.getMessage(), e);
        }
    }

    public void withConnectionVoid(SqlConsumer<Connection> work) {
        withConnection(conn -> {
            work.accept(conn);
            return null;
        });
    }

    /**
     * Exécute un bloc dans une transaction JDBC (supporte les appels imbriqués via ScopedValue).
     */
    public <R> R inTransaction(Supplier<R> work) {
        if (txConnection.isBound()) {
            // Déjà dans une transaction englobante
            return work.get();
        }

        try (Connection conn = pool.getConnection()) {
            boolean previousAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                R result = ScopedValue.where(txConnection, conn).call(work::get);
                conn.commit();
                return result;
            } catch (Throwable ex) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    ex.addSuppressed(rollbackEx);
                }
                switch (ex) {
                    case RuntimeException re -> throw re;
                    case Error err -> throw err;
                    default -> throw new DatabaseException("Erreur lors de la transaction : " + ex.getMessage(), ex);
                }
            } finally {
                try {
                    conn.setAutoCommit(previousAutoCommit);
                } catch (SQLException _) {
                    // Connexion en cours de libération
                }
            }
        } catch (SQLException e) {
            throw new DatabaseException("Impossible de démarrer une transaction : " + e.getMessage(), e);
        }
    }

    public void inTransactionVoid(Runnable work) {
        inTransaction(() -> {
            work.run();
            return null;
        });
    }

    /**
     * Lit une colonne H2 de type JSON sous forme de chaîne UTF-8 (gère byte[] et String).
     */
    public static String readJsonColumn(ResultSet rs, String columnName) throws SQLException {
        return switch (rs.getObject(columnName)) {
            case null -> null;
            case byte[] bytes -> new String(bytes, StandardCharsets.UTF_8);
            case Object raw -> raw.toString();
        };
    }

    // --- Implémentation javax.sql.DataSource ---

    @Override
    public Connection getConnection() throws SQLException {
        return pool.getConnection();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return pool.getConnection(username, password);
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return pool.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        pool.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        pool.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return pool.getLoginTimeout();
    }

    @Override
    public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return pool.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }
        return pool.unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return iface.isInstance(this) || pool.isWrapperFor(iface);
    }

    // --- Fermeture propre ---

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try (Connection conn = pool.getConnection(); Statement st = conn.createStatement()) {
            st.execute("SHUTDOWN");
        } catch (Exception e) {
            log.debug("Arrêt H2 : {}", e.getMessage());
        }
        try {
            pool.dispose();
        } catch (Exception e) {
            log.warn("Erreur lors de la fermeture du pool H2 : {}", e.getMessage());
        }
        log.info("Pool H2 fermé");
    }
}

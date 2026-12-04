package tk.tahri.eval.desktop.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class AppPreferences {

    private static final Logger log = LoggerFactory.getLogger(AppPreferences.class);
    private static final String PREF_FILE = "preferences.properties";

    private static final String KEY_EXPORT_DIR = "export.directory";

    private final Properties properties = new Properties();
    private final Path prefPath;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    public AppPreferences() {
        this.prefPath = AppPaths.getDataDir().resolve(PREF_FILE);
        load();
    }

    private void load() {
        lock.writeLock().lock();
        try {
            if (Files.exists(prefPath)) {
                try (InputStream in = Files.newInputStream(prefPath)) {
                    properties.load(in);
                } catch (Exception e) {
                    log.warn("Impossible de charger les préférences utilisateur depuis {} : {}", prefPath, e.getMessage());
                }
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void save() {
        try {
            if (prefPath.getParent() != null) {
                Files.createDirectories(prefPath.getParent());
            }
            Path tmpPath = prefPath.resolveSibling(PREF_FILE + ".tmp");
            try (OutputStream out = Files.newOutputStream(tmpPath)) {
                properties.store(out, "EvalStudio User Preferences");
            }
            Files.move(tmpPath, prefPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            log.error("Erreur lors de la sauvegarde des préférences utilisateur dans {} : {}", prefPath, e.getMessage());
        }
    }

    private String get(String key, String defaultValue) {
        lock.readLock().lock();
        try {
            return properties.getProperty(key, defaultValue);
        } finally {
            lock.readLock().unlock();
        }
    }

    private void set(String key, String value) {
        lock.writeLock().lock();
        try {
            if (value == null) {
                properties.remove(key);
            } else {
                properties.setProperty(key, value);
            }
            save();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public String getExportDirectory() {
        return get(KEY_EXPORT_DIR, System.getProperty("user.home"));
    }

    public void setExportDirectory(String dir) {
        set(KEY_EXPORT_DIR, dir);
    }
}

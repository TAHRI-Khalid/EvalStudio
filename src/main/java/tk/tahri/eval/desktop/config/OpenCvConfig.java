package tk.tahri.eval.desktop.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Chargement paresseux et thread-safe de la bibliothèque native OpenCV.
 * Évite de pénaliser le temps de démarrage de l'application tant qu'aucune
 * opération de vision par ordinateur n'est nécessaire.
 */
public final class OpenCvConfig {

    private static final Logger log = LoggerFactory.getLogger(OpenCvConfig.class);
    private static final AtomicBoolean loaded = new AtomicBoolean(false);
    private static final ReentrantLock loadLock = new ReentrantLock();

    private OpenCvConfig() {}

    public static void ensureLoaded() {
        if (loaded.get()) {
            return;
        }
        loadLock.lock();
        try {
            if (loaded.get()) {
                return;
            }
            try {
                nu.pattern.OpenCV.loadLocally();
                loaded.set(true);
                log.info("Bibliothèque native OpenCV chargée avec succès");
            } catch (Exception e) {
                log.error("Échec du chargement de la bibliothèque OpenCV native", e);
                throw new IllegalStateException("Impossible de charger la bibliothèque native OpenCV", e);
            }
        } finally {
            loadLock.unlock();
        }
    }
}

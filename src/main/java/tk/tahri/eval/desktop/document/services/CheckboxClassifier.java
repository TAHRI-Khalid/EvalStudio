package tk.tahri.eval.desktop.document.services;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tk.tahri.eval.desktop.document.vision.GrayImage;

import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class CheckboxClassifier implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CheckboxClassifier.class);

    private static final int CROP_SIZE = 28;
    private static final int PIXELS_PER_CROP = CROP_SIZE * CROP_SIZE;

    private final String modelPath;
    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile OrtEnvironment env;
    private volatile OrtSession session;

    public CheckboxClassifier(String modelPath) {
        this.modelPath = modelPath;
    }

    public void ensureInitialized() {
        if (session == null || env == null) {
            init();
        }
    }

    private void init() {
        lifecycleLock.writeLock().lock();
        try {
            if (session != null && env != null) {
                return;
            }
            try {
                Path path = Path.of(modelPath);
                if (!Files.exists(path) || Files.size(path) == 0) {
                    try (var in = getClass().getResourceAsStream("/model/eval_model.onnx")) {
                        if (in != null) {
                            if (path.getParent() != null) {
                                Files.createDirectories(path.getParent());
                            }
                            Files.copy(in, path, StandardCopyOption.REPLACE_EXISTING);
                            log.info("Modèle ONNX extrait depuis le classpath vers : {}", path.toAbsolutePath());
                        }
                    } catch (Exception ex) {
                        log.warn("Impossible d'extraire le modèle ONNX depuis le classpath : {}", ex.getMessage());
                    }
                }

                if (!Files.exists(path)) {
                    log.warn("Fichier modèle ONNX introuvable à : {}", path.toAbsolutePath());
                    return;
                }

                this.env = OrtEnvironment.getEnvironment();
                try (var options = new OrtSession.SessionOptions()) {
                    options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
                    int threads = Math.max(1, Runtime.getRuntime().availableProcessors());
                    options.setIntraOpNumThreads(threads);
                    this.session = env.createSession(modelPath, options);
                }

                log.info("ONNX Runtime initialisé avec le modèle : {} (inputs: {}, outputs: {})",
                        modelPath, session.getInputNames(), session.getOutputNames());
            } catch (Exception e) {
                log.error("Échec de l'initialisation de la session ONNX Runtime pour le modèle : {}", modelPath, e);
            }
        } finally {
            lifecycleLock.writeLock().unlock();
        }
    }

    public int[] predictClasses(List<GrayImage> crops) {
        if (crops == null || crops.isEmpty()) {
            return new int[0];
        }

        ensureInitialized();

        int batchSize = crops.size();
        FloatBuffer buffer = FloatBuffer.allocate(batchSize * PIXELS_PER_CROP);

        for (GrayImage crop : crops) {
            if (crop.height() != CROP_SIZE || crop.width() != CROP_SIZE) {
                throw new IllegalArgumentException("Taille attendue du crop : " + CROP_SIZE + "x" + CROP_SIZE
                        + ", obtenu : " + crop.width() + "x" + crop.height());
            }
            byte[] pixels = crop.pixels();
            for (int i = 0; i < PIXELS_PER_CROP; i++) {
                float normalized = ((pixels[i] & 0xFF) - 127.5f) / 127.5f;
                buffer.put(normalized);
            }
        }
        buffer.flip();

        long[] shape = new long[]{batchSize, 1, CROP_SIZE, CROP_SIZE};
        lifecycleLock.readLock().lock();
        try {
            if (session == null || env == null) {
                throw new IllegalStateException("La session ONNX Runtime n'est pas initialisée");
            }
            try (var tensor = OnnxTensor.createTensor(env, buffer, shape);
                 var result = session.run(Map.of("input", tensor))) {

                float[][] outputs = (float[][]) result.get(0).getValue();
                int[] predictions = new int[batchSize];

                for (int i = 0; i < batchSize; i++) {
                    float[] logits = outputs[i];
                    int maxIdx = 0;
                    float maxVal = logits[0];
                    for (int j = 1; j < logits.length; j++) {
                        if (logits[j] > maxVal) {
                            maxVal = logits[j];
                            maxIdx = j;
                        }
                    }
                    predictions[i] = maxIdx;
                }

                return predictions;
            } catch (OrtException e) {
                log.error("Erreur d'inférence ONNX Runtime", e);
                throw new RuntimeException("Inférence échouée", e);
            }
        } finally {
            lifecycleLock.readLock().unlock();
        }
    }

    public boolean isChecked(int classId) {
        return classId == 1 || classId == 3;
    }

    public boolean isReady() {
        return session != null;
    }

    @Override
    public void close() {
        lifecycleLock.writeLock().lock();
        try {
            if (session != null) {
                try {
                    session.close();
                } catch (OrtException e) {
                    log.warn("Erreur à la fermeture d'OrtSession", e);
                }
                session = null;
            }
            if (env != null) {
                env.close();
                env = null;
            }
            log.info("Ressources ONNX Runtime libérées");
        } finally {
            lifecycleLock.writeLock().unlock();
        }
    }
}

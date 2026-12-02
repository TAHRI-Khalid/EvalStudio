package tk.tahri.eval.desktop.db;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tk.tahri.eval.desktop.config.AppContext;
import tk.tahri.eval.desktop.document.entities.UncorrectedPage;
import tk.tahri.eval.desktop.document.entities.UncorrectedPageSource;
import tk.tahri.eval.desktop.model.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JdbcBackwardCompatibilityTest {

    @Test
    @DisplayName("Vérifie la persistance complète JDBC (Duration en ns, JSON, Enum, transactions rollback)")
    void testJdbcPersistenceAndTransactionRollback() {
        try (AppContext ctx = AppContext.createForTests("compat_" + UUID.randomUUID())) {
            Group g = new Group();
            g.setName("L3 Info");
            g.setEtablissement("FST");
            g.setSection("GL");
            g.setYear("2025/2026");
            g = ctx.groupRepository().save(g);
            assertNotNull(g.getId());

            Evaluation eval = new Evaluation();
            eval.setGroupId(g.getId());
            eval.setDesignation("Examen Final");
            eval.setType(Evaluation.TYPE_FIN_MODULE);
            eval.setCreatedAt(LocalDate.of(2026, 6, 15));
            eval.setStartDateTime(LocalDateTime.of(2026, 6, 15, 9, 30));
            eval.setDuration(Duration.ofMinutes(90));
            eval.setQuestions(List.of(new Question(
                    UUID.randomUUID().toString(),
                    "2 + 2 = ?",
                    null,
                    false,
                    2.0,
                    0.0,
                    -0.5,
                    List.of(
                            new Answer(UUID.randomUUID().toString(), "4", true),
                            new Answer(UUID.randomUUID().toString(), "5", false)
                    )
            )));
            eval = ctx.evaluationRepository().save(eval);

            Evaluation reloaded = ctx.evaluationRepository().findById(eval.getId()).orElseThrow();
            assertEquals(Duration.ofMinutes(90), reloaded.getDuration());
            assertEquals(LocalDate.of(2026, 6, 15), reloaded.getCreatedAt());
            assertEquals(LocalDateTime.of(2026, 6, 15, 9, 30), reloaded.getStartDateTime());
            assertEquals(1, reloaded.getQuestions().size());
            assertEquals("2 + 2 = ?", reloaded.getQuestions().getFirst().content());

            UncorrectedPage up = ctx.uncorrectedPageRepository().save(
                    new UncorrectedPage(g.getId(), eval.getId(), "page_1.png", UncorrectedPageSource.BARCODE_ERROR)
            );
            assertEquals(1, ctx.uncorrectedPageRepository().findByEvaluationId(eval.getId()).size());
            assertEquals(UncorrectedPageSource.BARCODE_ERROR, ctx.uncorrectedPageRepository().findById(up.getId()).orElseThrow().getSource());

            // Vérifie le rollback transactionnel
            String groupId = g.getId();
            assertThrows(IllegalStateException.class, () -> ctx.databaseManager().inTransactionVoid(() -> {
                ctx.groupRepository().deleteById(groupId);
                throw new IllegalStateException("Rollback simulé");
            }));
            assertTrue(ctx.groupRepository().findById(groupId).isPresent(),
                    "Le groupe doit toujours exister après un rollback transactionnel");
        }
    }

    @Test
    @DisplayName("Vérifie la lecture d'une base evaldb.mv.db existante créée sous Hibernate")
    void testExistingHibernateDatabaseReadable(@TempDir Path tempDir) throws Exception {
        Path existingDb = Path.of("data", "evaldb.mv.db");
        if (!Files.exists(existingDb)) {
            return; // Ignoré si aucune base locale n'est présente dans l'espace de travail
        }
        Path copiedDb = tempDir.resolve("evaldb.mv.db");
        Files.copy(existingDb, copiedDb);

        String url = "jdbc:h2:file:" + tempDir.resolve("evaldb").toAbsolutePath() + ";DB_CLOSE_DELAY=-1";
        try (DatabaseManager db = new DatabaseManager(url, "sa", "");
             AppContext ctx = new AppContext(db)) {
            List<Group> groups = ctx.groupRepository().findAllByOrderByCreatedAtDesc();
            assertNotNull(groups);
            for (Group g : groups) {
                assertNotNull(g.getId());
                List<Evaluation> evals = ctx.evaluationRepository().findByGroupIdOrderByCreatedAtDesc(g.getId());
                assertNotNull(evals);
                for (Evaluation e : evals) {
                    assertNotNull(e.getId());
                    assertNotNull(e.getQuestions());
                }
            }
        }
    }
}

package tk.tahri.eval.desktop.db;

import java.sql.Statement;

/**
 * Initialise le schéma H2 en garantissant une compatibilité 100 % identique
 * avec les bases evaldb.mv.db créées par Hibernate/Spring Data JPA.
 */
public final class SchemaInitializer {

    private SchemaInitializer() {}

    public static void initialize(DatabaseManager db) {
        db.withConnectionVoid(conn -> {
            try (Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE IF NOT EXISTS "groups" (
                            "ID" CHARACTER VARYING(255) NOT NULL PRIMARY KEY,
                            "CREATED_AT" TIMESTAMP(6) WITH TIME ZONE,
                            "ETABLISSEMENT" CHARACTER VARYING(255),
                            "LOGO_URL" CHARACTER VARYING(255),
                            "NAME" CHARACTER VARYING(255),
                            "SECTION" CHARACTER VARYING(255),
                            "THEME" CHARACTER VARYING(255),
                            "ACADEMIC_YEAR" CHARACTER VARYING(255)
                        )
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS "ENROLLMENTS" (
                            "ID" CHARACTER VARYING(255) NOT NULL PRIMARY KEY,
                            "ENABLE" BOOLEAN NOT NULL,
                            "ENROLLED_AT" TIMESTAMP(6) WITH TIME ZONE,
                            "FIRST_NAME" CHARACTER VARYING(255),
                            "GROUP_ID" CHARACTER VARYING(255),
                            "LAST_NAME" CHARACTER VARYING(255),
                            "MATRICULATION" CHARACTER VARYING(255),
                            "ROLE" ENUM('OWNER', 'STUDENT', 'TEACHER'),
                            "UID" CHARACTER VARYING(255)
                        )
                        """);
                st.execute("""
                        CREATE INDEX IF NOT EXISTS "GROUP_ROLE_ENABLE_IDX"
                        ON "ENROLLMENTS"("GROUP_ID", "ROLE", "ENABLE")
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS "EVALUATIONS" (
                            "ID" CHARACTER VARYING(255) NOT NULL PRIMARY KEY,
                            "ANSWERS_SHUFFLE" BOOLEAN NOT NULL,
                            "COLUMN_COUNT" INTEGER NOT NULL,
                            "CREATED_AT" DATE,
                            "DEFAULT_SCORE_IF_CORRECT" FLOAT(53) NOT NULL,
                            "DEFAULT_SCORE_IF_EMPTY" FLOAT(53) NOT NULL,
                            "DEFAULT_SCORE_IF_INCORRECT" FLOAT(53) NOT NULL,
                            "DESIGNATION" CHARACTER VARYING(255),
                            "DOUBLE_SIDED" BOOLEAN NOT NULL,
                            "DURATION" NUMERIC(21, 0),
                            "ENABLE" BOOLEAN NOT NULL,
                            "GROUP_ID" CHARACTER VARYING(255),
                            "QUESTION_SHUFFLE" BOOLEAN NOT NULL,
                            "QUESTIONS" JSON,
                            "SAME_SCORE" BOOLEAN NOT NULL,
                            "START_DATE_TIME" TIMESTAMP(6),
                            "STATE" ENUM('ARCHIVED', 'CONCEPTION', 'PRINTED'),
                            "TYPE" CHARACTER VARYING(255),
                            "UID" CHARACTER VARYING(255)
                        )
                        """);
                st.execute("""
                        CREATE INDEX IF NOT EXISTS "GROUP_CREATED_IDX"
                        ON "EVALUATIONS"("GROUP_ID", "CREATED_AT")
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS "BLUEPRINT_PAPER_ASSESSMENTS" (
                            "ID" CHARACTER VARYING(255) NOT NULL PRIMARY KEY,
                            "BLUEPRINT_PAGES" JSON,
                            "EVALUATION_ID" CHARACTER VARYING(255),
                            "GROUP_ID" CHARACTER VARYING(255),
                            "STUDENT" JSON
                        )
                        """);
                st.execute("""
                        CREATE INDEX IF NOT EXISTS "BP_PAPER_GROUP_EVAL_IDX"
                        ON "BLUEPRINT_PAPER_ASSESSMENTS"("GROUP_ID", "EVALUATION_ID")
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS "UNCORRECTED_PAGES" (
                            "ID" CHARACTER VARYING(255) NOT NULL PRIMARY KEY,
                            "EVALUATION_ID" CHARACTER VARYING(255),
                            "FILENAME" CHARACTER VARYING(255),
                            "GROUP_ID" CHARACTER VARYING(255),
                            "SOURCE" ENUM('BARCODE_ERROR', 'MARKS_ERROR', 'PAGE_NOT_BELONG')
                        )
                        """);
                st.execute("""
                        CREATE INDEX IF NOT EXISTS "UNCORRECTED_EVAL_IDX"
                        ON "UNCORRECTED_PAGES"("EVALUATION_ID")
                        """);
            }
        });
    }
}

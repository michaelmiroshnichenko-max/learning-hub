package dev.learninghub.note;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.learninghub.TestDb;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** S3d: V6 adds {@code note.status} (FR-11). Existing notes become NEW. Runs in a throwaway schema. */
@QuarkusTest
@Tag("FR-11")
class NoteStatusMigrationTest {

    private static final UUID OWNER = UUID.randomUUID();

    @Inject
    DataSource dataSource;

    private final String schema = "v6_check_" + UUID.randomUUID().toString().replace("-", "");

    @AfterEach
    void dropSchema() throws SQLException {
        TestDb.execute(dataSource, "DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void fr11_existingNotesGetNewAndStatusIsRequiredAndChecked() throws SQLException {
        flyway("5").migrate();
        TestDb.execute(dataSource, "INSERT INTO " + schema + ".account (id, login, subject) VALUES (?, 'old', 'old')",
                OWNER);
        long existing = insertNote();

        flyway(null).migrate();

        assertEquals(Optional.of("NEW"), statusOf(existing));
        assertEquals(Optional.of("NEW"), statusOf(insertNote()));
        assertEquals(Optional.of("NO"), TestDb.queryString(dataSource, """
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'note' AND column_name = 'status'""", schema));
        for (String allowed : new String[] {"LEARNING", "LEARNED", "NEW"}) {
            TestDb.execute(dataSource, "UPDATE " + schema + ".note SET status = ? WHERE id = ?", allowed, existing);
        }
        assertThrows(SQLException.class, () -> TestDb.execute(dataSource,
                "UPDATE " + schema + ".note SET status = 'DONE' WHERE id = ?", existing));
        assertThrows(SQLException.class, () -> TestDb.execute(dataSource,
                "UPDATE " + schema + ".note SET status = NULL WHERE id = ?", existing));
    }

    private long insertNote() {
        return TestDb.queryLong(dataSource, "INSERT INTO " + schema + ".note "
                + "(id, owner_id, title, body, created_at, updated_at) "
                + "VALUES (nextval('" + schema + ".note_seq'), ?, 't', 'b', now(), now()) RETURNING id", OWNER);
    }

    private Optional<String> statusOf(long id) {
        return TestDb.queryString(dataSource, "SELECT status FROM " + schema + ".note WHERE id = ?", id);
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .createSchemas(true)
                .locations("classpath:db/migration");
        return (target == null ? config : config.target(target)).load();
    }
}

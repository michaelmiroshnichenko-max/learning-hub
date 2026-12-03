package dev.learninghub.account;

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

/**
 * S3b (ADR 0008): V4 adds {@code account.subject text NOT NULL UNIQUE} both on an empty database and on one that
 * already has account rows. Each test migrates the real scripts into its own throwaway schema.
 */
@QuarkusTest
@Tag("FR-9")
class AccountSubjectMigrationTest {

    private static final UUID DEV_USER = UUID.fromString("00000000-0000-0000-0000-00000000000d");
    private static final UUID OTHER_USER = UUID.fromString("00000000-0000-0000-0000-00000000000e");

    @Inject
    DataSource dataSource;

    private final String schema = "v4_check_" + UUID.randomUUID().toString().replace("-", "");

    @AfterEach
    void dropSchema() throws SQLException {
        TestDb.execute(dataSource, "DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void fr9_v4RunsOnEmptyDatabase() throws SQLException {
        flyway(null).migrate();

        assertSubjectIsRequiredAndUnique();
    }

    @Test
    void fr9_v4BackfillsPreExistingAccounts() throws SQLException {
        flyway("3").migrate();
        TestDb.execute(dataSource, "INSERT INTO " + schema + ".account (id, login) VALUES (?, 'dev-user'), "
                + "(?, 'other-user')", DEV_USER, OTHER_USER);

        flyway(null).migrate();

        assertEquals(Optional.of("unmapped:" + DEV_USER), subjectOf(DEV_USER));
        assertEquals(Optional.of("unmapped:" + OTHER_USER), subjectOf(OTHER_USER));
        assertSubjectIsRequiredAndUnique();
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .createSchemas(true)
                .locations("classpath:db/migration");
        return (target == null ? config : config.target(target)).load();
    }

    private Optional<String> subjectOf(UUID id) {
        return TestDb.queryString(dataSource, "SELECT subject FROM " + schema + ".account WHERE id = ?", id);
    }

    private void assertSubjectIsRequiredAndUnique() throws SQLException {
        assertEquals(Optional.of("NO"), TestDb.queryString(dataSource, """
                SELECT is_nullable FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'account' AND column_name = 'subject'""", schema));
        assertEquals(Optional.of("text"), TestDb.queryString(dataSource, """
                SELECT data_type FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'account' AND column_name = 'subject'""", schema));
        assertEquals(1, TestDb.queryLong(dataSource, """
                SELECT count(*) FROM pg_constraint c
                WHERE c.conrelid = (quote_ident(?) || '.account')::regclass AND c.contype = 'u'
                  AND c.conkey = ARRAY[(SELECT a.attnum FROM pg_attribute a
                                        WHERE a.attrelid = c.conrelid AND a.attname = 'subject')]""", schema));

        String insert = "INSERT INTO " + schema + ".account (id, login, subject) VALUES (?, ?, ?)";
        TestDb.execute(dataSource, insert, UUID.randomUUID(), "first", "same-subject");
        assertThrows(SQLException.class,
                () -> TestDb.execute(dataSource, insert, UUID.randomUUID(), "second", "same-subject"));
        assertThrows(SQLException.class, () -> TestDb.execute(dataSource,
                "INSERT INTO " + schema + ".account (id, login) VALUES (?, 'third')", UUID.randomUUID()));
    }
}

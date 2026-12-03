package dev.learninghub.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.learninghub.TestDb;
import dev.learninghub.TestUser;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * S1.3, S3b: the test seed (db/seed) maps alice, bob and carol to accounts by their realm subject, dave has none,
 * and that location is never enabled in production.
 */
@QuarkusTest
class SeedLocationTest {

    /** Account ids of the dev seed (db/dev-seed). */
    private static final UUID DEV_ALICE = UUID.fromString("d0000000-0000-4000-8000-0000000a11ce");
    private static final UUID DEV_BOB = UUID.fromString("d0000000-0000-4000-8000-000000000b0b");

    @Inject
    DataSource dataSource;

    @Test
    void seedAccountsMatchTestUsers() {
        for (TestUser user : List.of(TestUser.ALICE, TestUser.BOB, TestUser.CAROL)) {
            assertEquals(Optional.of(user.id()), TestDb.queryString(dataSource,
                    "SELECT id::text FROM account WHERE subject = ? AND login = ?", user.subject(), user.username()));
        }
        assertEquals(Optional.of("0"), TestDb.queryString(dataSource,
                "SELECT count(*)::text FROM account WHERE subject = ?", TestUser.DAVE.subject()));
    }

    @Test
    void seedLocationIsEnabledOnlyInDevAndTestProfiles() throws IOException {
        List<String> lines = Files.readAllLines(Path.of("src/main/resources/application.properties")).stream()
                .map(String::strip)
                .toList();

        assertTrue(lines.contains("quarkus.flyway.locations=db/migration"));
        List<String> seedLines = lines.stream().filter(l -> l.contains("db/seed")).toList();
        assertTrue(!seedLines.isEmpty());
        assertTrue(seedLines.stream().allMatch(l -> l.startsWith("%dev.") || l.startsWith("%test.")),
                () -> "db/seed outside %dev/%test: " + seedLines);
    }

    @Test
    void devSeedLocationIsEnabledOnlyInDevProfile() throws IOException {
        List<String> devSeedLines = Files.readAllLines(Path.of("src/main/resources/application.properties")).stream()
                .map(String::strip)
                .filter(l -> l.contains("db/dev-seed"))
                .toList();

        assertEquals(List.of("%dev.quarkus.flyway.locations=db/migration,db/dev-seed"), devSeedLines);
    }

    @Test
    void devSeedIsNotAppliedInTestProfile() {
        assertEquals(Optional.of("0"), TestDb.queryString(dataSource,
                "SELECT count(*)::text FROM flyway_schema_history WHERE script LIKE '%dev_seed%'"));
        assertEquals(Optional.of("0"), TestDb.queryString(dataSource,
                "SELECT count(*)::text FROM account WHERE id IN (?, ?)", DEV_ALICE, DEV_BOB));
    }
}

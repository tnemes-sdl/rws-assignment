package com.example.text.stats;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Persistence across a restart, with the production configuration (file-based H2, MySQL mode, schema.sql).
 * DriverManagerDataSource opens a new connection per call and H2 closes the file when the last one closes,
 * so the second data source really reads the data back from disk.
 */
class TextEventRepositoryPersistenceTest {

    @TempDir
    Path dir;

    private DataSource startDatabase() {
        DataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:file:" + dir.resolve("stats") + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE");
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
        return dataSource;
    }

    @Test
    void eventsSurviveARestartAndTheSchemaScriptIsSafeToRunAgain() {
        new TextEventRepository(JdbcClient.create(startDatabase())).save(7, Instant.parse("2026-01-01T12:00:00Z"));

        // "Restart": new data source on the same file; schema.sql runs again as on every application start.
        TextEventRepository afterRestart = new TextEventRepository(JdbcClient.create(startDatabase()));

        assertThat(afterRestart.totals()).isEqualTo(new EventAggregate(1, 7, 7.0));
    }
}

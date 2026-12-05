package org.wonik.coreviaai_be.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class FlywayResolverDiagnosticTest {
    @Test
    void reportMigrationResolverFailure() {
        try {
            Flyway.configure()
                .dataSource("jdbc:h2:mem:flyway-diagnostic;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "")
                .locations("classpath:db/migration")
                .load()
                .info();
        } catch (RuntimeException exception) {
            throw new AssertionError("Flyway resolver diagnostic: " + exception.getMessage(), exception);
        }
    }
}

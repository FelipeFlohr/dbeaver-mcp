package dev.felipeflohr.dbeavermcp.e2e;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

abstract class PostgresE2EIT extends OfficialDatabaseE2EIT {

    private static final String COUNT_MCP_SESSIONS = "SELECT COUNT(*) FROM pg_stat_activity WHERE application_name = '"
            + PostgresE2EDatabase.APPLICATION_NAME + "'";
    private static final Duration SESSION_SETTLE_TIMEOUT = Duration.ofSeconds(10);

    @Test
    void driverPropertiesFromDbeaverArePassed() {
        ToolResult result = support.query(List.of("SELECT application_name FROM pg_stat_activity WHERE pid = pg_backend_pid()"));

        assertThat(result.firstRowsJson()).isEqualTo("\"" + PostgresE2EDatabase.APPLICATION_NAME + "\"");
    }

    @Test
    void connectionIsClosedAfterTheCall() {
        ToolResult result = support.query(List.of(COUNT_MCP_SESSIONS));

        assertThat(result.firstRowsJson()).isEqualTo("1");
        assertThat(mcpSessionsSettled()).isZero();
    }

    private long mcpSessionsSettled() {
        Instant giveUp = Instant.now().plus(SESSION_SETTLE_TIMEOUT);
        long sessions = support.count(COUNT_MCP_SESSIONS);
        while (sessions > 0 && Instant.now().isBefore(giveUp)) {
            pause();
            sessions = support.count(COUNT_MCP_SESSIONS);
        }
        return sessions;
    }

    private static void pause() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

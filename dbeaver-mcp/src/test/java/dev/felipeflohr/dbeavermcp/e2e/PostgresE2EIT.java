package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.Waits;
import org.junit.jupiter.api.Test;

import java.time.Duration;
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
        assertThat(Waits.until(() -> support.count(COUNT_MCP_SESSIONS), sessions -> sessions == 0, SESSION_SETTLE_TIMEOUT)).isZero();
    }
}

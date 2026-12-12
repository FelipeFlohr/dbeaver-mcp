package dev.felipeflohr.dbeavermcp.e2e;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

abstract class PostgresE2EIT extends OfficialDatabaseE2EIT {

    @Test
    void driverPropertiesFromDbeaverArePassed() {
        ToolResult result = support.query(List.of("SELECT application_name FROM pg_stat_activity WHERE pid = pg_backend_pid()"));

        assertThat(result.firstRowsJson()).isEqualTo("\"" + PostgresE2EDatabase.APPLICATION_NAME + "\"");
    }
}

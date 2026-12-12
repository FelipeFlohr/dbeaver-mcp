package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public record OracleE2EDatabase(
        Supplier<JdbcDatabaseContainer<?>> containers,
        String database,
        boolean sid
) implements E2EDatabase {

    private static final String SID_OR_SERVICE = "@dbeaver-sid-service@";

    public static OracleE2EDatabase oracle11() {
        return new OracleE2EDatabase(
                OracleXeContainers::oracle11,
                "xe",
                true
        );
    }

    public static OracleE2EDatabase latest() {
        return new OracleE2EDatabase(
                OracleFreeContainers::latest,
                "freepdb1",
                false
        );
    }

    @Override
    public JdbcDatabaseContainer<?> newContainer() {
        return containers.get();
    }

    @Override
    public String provider() {
        return "oracle";
    }

    @Override
    public String driver() {
        return "oracle_thin";
    }

    @Override
    public void describe(ConnectionFixture connection, JdbcDatabaseContainer<?> container) {
        connection.host(container.getHost())
                .port(String.valueOf(container.getFirstMappedPort()))
                .database(database)
                .configuration("provider-properties", Map.of(SID_OR_SERVICE, sid ? "SID" : "SERVICE"));
    }

    @Override
    public String createItemsTable() {
        return "CREATE TABLE e2e_items (id NUMBER(10) PRIMARY KEY, name VARCHAR2(50))";
    }

    @Override
    public List<String> typesSetup() {
        return List.of(
                "CREATE TABLE e2e_types (payload RAW(16))",
                "INSERT INTO e2e_types VALUES (HEXTORAW('010203'))"
        );
    }

    @Override
    public String slowQuery() {
        return "SELECT COUNT(*) FROM all_objects a, all_objects b, all_objects c";
    }

    @Override
    public List<JsonTypeCase> typeCases() {
        return List.of(
                new JsonTypeCase("date", "SELECT DATE '2024-01-02' FROM dual", "\"2024-01-02T00:00:00\""),
                new JsonTypeCase("timestamp", "SELECT TIMESTAMP '2024-07-02 13:45:30' FROM dual", "\"2024-07-02T13:45:30\""),
                new JsonTypeCase("timestamp with time zone", "SELECT TIMESTAMP '2024-01-02 03:04:05 +02:00' FROM dual", "\"2024-01-02T03:04:05+02:00\""),
                new JsonTypeCase("number", "SELECT CAST(1.5 AS NUMBER(10, 2)) FROM dual", "1.5"),
                new JsonTypeCase("large number", "SELECT 100000000000000000000 FROM dual", "100000000000000000000"),
                new JsonTypeCase("interval year to month", "SELECT INTERVAL '1-2' YEAR TO MONTH FROM dual", "\"1-2\""),
                new JsonTypeCase("raw", "SELECT payload FROM e2e_types", "\"AQID\""),
                new JsonTypeCase("null", "SELECT CAST(NULL AS NUMBER) FROM dual", "null")
        );
    }

    @Override
    public Duration settleAfterSchemaCreation() {
        return Duration.ofSeconds(5);
    }
}

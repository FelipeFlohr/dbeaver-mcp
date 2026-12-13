package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;

public record PostgresE2EDatabase(
        String tag
) implements E2EDatabase {

    public static final String APPLICATION_NAME = "dbeaver-mcp-e2e";

    @Override
    public JdbcDatabaseContainer<?> newContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres").withTag(tag));
    }

    @Override
    public String provider() {
        return "postgresql";
    }

    @Override
    public String driver() {
        return "postgres-jdbc";
    }

    @Override
    public int internalPort() {
        return 5432;
    }

    @Override
    public void describe(ConnectionFixture connection, JdbcDatabaseContainer<?> container) {
        connection.host(container.getHost())
                .port(String.valueOf(container.getFirstMappedPort()))
                .database(container.getDatabaseName())
                .property("ApplicationName", APPLICATION_NAME);
    }

    @Override
    public String createItemsTable() {
        return "CREATE TABLE e2e_items (id INTEGER PRIMARY KEY, name VARCHAR(50))";
    }

    @Override
    public List<String> typesSetup() {
        return List.of(
                "CREATE TABLE e2e_types (payload BYTEA)",
                "INSERT INTO e2e_types VALUES (decode('010203', 'hex'))"
        );
    }

    @Override
    public String slowQuery() {
        return "SELECT pg_sleep(5)";
    }

    @Override
    public List<JsonTypeCase> typeCases() {
        return List.of(
                new JsonTypeCase("date", "SELECT DATE '2024-07-02'", "\"2024-07-02\""),
                new JsonTypeCase("time", "SELECT TIME '13:45:30'", "\"13:45:30\""),
                new JsonTypeCase("timestamp", "SELECT TIMESTAMP '2024-07-02 13:45:30'", "\"2024-07-02T13:45:30\""),
                new JsonTypeCase("timestamptz", "SELECT CAST('2024-01-02 03:04:05+00' AS timestamptz)", "\"2024-01-02T03:04:05Z\""),
                new JsonTypeCase("numeric", "SELECT CAST(1.5 AS numeric(38, 10))", "1.5000000000"),
                new JsonTypeCase("large numeric", "SELECT CAST(100000000000000000000 AS numeric(30, 0))", "100000000000000000000"),
                new JsonTypeCase("boolean", "SELECT true", "true"),
                new JsonTypeCase("uuid", "SELECT CAST('a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11' AS uuid)", "\"a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11\""),
                new JsonTypeCase("json", "SELECT CAST('{\"a\":1}' AS json)", "\"{\\\"a\\\":1}\""),
                new JsonTypeCase("jsonb", "SELECT CAST('{\"a\":1}' AS jsonb)", "\"{\\\"a\\\": 1}\""),
                new JsonTypeCase("int array", "SELECT ARRAY[1, 2]", "\"{1,2}\""),
                new JsonTypeCase("interval", "SELECT CAST('1 day 02:03:04' AS interval)", "\"1 days 2 hours 3 mins 4 secs\""),
                new JsonTypeCase("text", "SELECT CAST('plain text' AS text)", "\"plain text\""),
                new JsonTypeCase("bytea", "SELECT payload FROM e2e_types", "\"AQID\""),
                new JsonTypeCase("null", "SELECT CAST(NULL AS integer)", "null")
        );
    }
}

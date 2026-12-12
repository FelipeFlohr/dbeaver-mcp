package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.firebirdsql.testcontainers.FirebirdContainer;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.utility.DockerImageName;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record FirebirdE2EDatabase(
        Supplier<JdbcDatabaseContainer<?>> containers,
        boolean booleanType
) implements E2EDatabase {

    private static final String JDBC_PREFIX = "jdbc:";

    public static FirebirdE2EDatabase firebird25() {
        return new FirebirdE2EDatabase(Firebird25Container::new, false);
    }

    public static FirebirdE2EDatabase latest() {
        return new FirebirdE2EDatabase(() -> new FirebirdContainer<>(DockerImageName.parse(FirebirdContainer.IMAGE).withTag("5.0.4")), true);
    }

    @Override
    public JdbcDatabaseContainer<?> newContainer() {
        return containers.get();
    }

    @Override
    public String provider() {
        return "jaybird";
    }

    @Override
    public String driver() {
        return "jaybird";
    }

    @Override
    public int internalPort() {
        return 3050;
    }

    @Override
    public void describe(ConnectionFixture connection, JdbcDatabaseContainer<?> container) {
        URI url = URI.create(container.getJdbcUrl().substring(JDBC_PREFIX.length()));
        connection.host(container.getHost())
                .port(String.valueOf(url.getPort()))
                .database(url.getPath().substring(1));
    }

    @Override
    public String createItemsTable() {
        return "CREATE TABLE e2e_items (id INTEGER NOT NULL PRIMARY KEY, name VARCHAR(50))";
    }

    @Override
    public List<String> typesSetup() {
        return List.of(
                "CREATE TABLE e2e_types (payload BLOB SUB_TYPE 0, text_value BLOB SUB_TYPE TEXT)",
                "INSERT INTO e2e_types VALUES (x'010203', 'blob text')"
        );
    }

    @Override
    public String slowQuery() {
        return "SELECT COUNT(*) FROM RDB$FIELDS a, RDB$FIELDS b, RDB$FIELDS c, RDB$FIELDS d";
    }

    @Override
    public List<JsonTypeCase> typeCases() {
        List<JsonTypeCase> cases = new ArrayList<>(List.of(
                new JsonTypeCase("date", "SELECT CAST('2024-07-02' AS DATE) FROM RDB$DATABASE", "\"2024-07-02\""),
                new JsonTypeCase("time", "SELECT CAST('13:45:30' AS TIME) FROM RDB$DATABASE", "\"13:45:30\""),
                new JsonTypeCase("timestamp", "SELECT CAST('2024-01-02 03:04:05' AS TIMESTAMP) FROM RDB$DATABASE", "\"2024-01-02T03:04:05\""),
                new JsonTypeCase("numeric", "SELECT CAST(1.5 AS NUMERIC(18, 4)) FROM RDB$DATABASE", "1.5000"),
                new JsonTypeCase("blob", "SELECT payload FROM e2e_types", "\"AQID\""),
                new JsonTypeCase("text blob", "SELECT text_value FROM e2e_types", "\"blob text\""),
                new JsonTypeCase("null", "SELECT CAST(NULL AS INTEGER) FROM RDB$DATABASE", "null")
        ));
        if (booleanType) {
            cases.add(new JsonTypeCase("boolean", "SELECT TRUE FROM RDB$DATABASE", "true"));
        }
        return cases;
    }
}

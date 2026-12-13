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
        boolean sid,
        String serializedXmlJson
) implements E2EDatabase {

    private static final String SID_OR_SERVICE = "@dbeaver-sid-service@";

    public static OracleE2EDatabase oracle11() {
        return new OracleE2EDatabase(
                OracleXeContainers::oracle11,
                "xe",
                true,
                "\"<a>1</a>\""
        );
    }

    public static OracleE2EDatabase latest() {
        return new OracleE2EDatabase(
                OracleFreeContainers::latest,
                "freepdb1",
                false,
                "\"<a>1</a>\\n\""
        );
    }

    @Override
    public JdbcDatabaseContainer<?> newContainer() {
        return containers.get();
    }

    @Override
    public Map<String, String> adminProperties() {
        return Map.of("oracle.jdbc.timezoneAsRegion", "false");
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
    public int internalPort() {
        return 1521;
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
                "CREATE TABLE e2e_types (payload RAW(16), text_value CLOB, binary_value BLOB, xml_value XMLTYPE)",
                "INSERT INTO e2e_types VALUES (HEXTORAW('010203'), 'clob text', HEXTORAW('DEAD'), XMLTYPE('<a>1</a>'))"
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
                new JsonTypeCase("interval day to second", "SELECT INTERVAL '1 02:03:04' DAY TO SECOND FROM dual", "\"1 2:3:4.0\""),
                new JsonTypeCase("clob", "SELECT text_value FROM e2e_types", "\"clob text\""),
                new JsonTypeCase("blob", "SELECT binary_value FROM e2e_types", "\"3q0=\""),
                new JsonTypeCase("xmltype", "SELECT xml_value FROM e2e_types", serializedXmlJson),
                new JsonTypeCase("null", "SELECT CAST(NULL AS NUMBER) FROM dual", "null")
        );
    }

    @Override
    public Duration settleAfterSchemaCreation() {
        return Duration.ofSeconds(5);
    }
}

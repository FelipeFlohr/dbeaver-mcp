package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ProjectFixture;
import dev.felipeflohr.dbeavermcp.testsupport.TestDrivers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CommunityDatabaseE2EIT {

    private static final String MYSQL = "legacy";
    private static final String POSTGRES = "erp";
    private static final int MYSQL_PORT = 3306;
    private static final int ITEM_COUNT = 3;
    private static final String SELECT_ITEMS = "SELECT id, name FROM e2e_items ORDER BY id";
    private static final String ADVISORY_LOCK = "SELECT pg_try_advisory_xact_lock(42)";

    private final MySQLContainer mysql = new MySQLContainer(DockerImageName.parse("mysql").withTag("8.4"));
    private final PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres").withTag("latest"));

    @BeforeAll
    void startDatabases() throws SQLException {
        mysql.setPortBindings(List.of(freePort() + ":" + MYSQL_PORT));
        mysql.start();
        postgres.start();
        try (Connection connection = mysql.createConnection("")) {
            E2ESupport.execute(connection, "CREATE TABLE e2e_items (id INTEGER PRIMARY KEY, name VARCHAR(50))");
            E2ESupport.execute(connection, "CREATE TABLE e2e_years (founded YEAR)");
            E2ESupport.execute(connection, "INSERT INTO e2e_years VALUES (2024)");
            E2ESupport.insertItems(connection, ITEM_COUNT);
        }
    }

    @AfterAll
    void stopDatabases() {
        mysql.stop();
        postgres.stop();
    }

    @Test
    void mysqlWithoutScriptIsUnavailableWithNoDialect() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql());

        try (McpServer server = McpServer.start(layout)) {
            JsonNode connection = server.connection(MYSQL);

            assertThat(connection.path("available").asBoolean()).isFalse();
            assertThat(connection.path("unavailableReason").asString()).isEqualTo("NO_DIALECT");
            assertThat(connection.path("detail").asString()).contains("databases/mysql/dialect.groovy");
        }
    }

    @Test
    void mysqlWithScriptAndJarInTheFolderIsQueryable() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            JsonNode connection = server.connection(MYSQL);
            ToolResult result = server.query(MYSQL, List.of(SELECT_ITEMS));

            assertThat(connection.path("driverSource").asString()).isEqualTo("OVERRIDE");
            assertThat(connection.path("dialect").asString()).isEqualTo("SCRIPT");
            assertThat(result.firstRowsJson()).isEqualTo("1,\"item 1\"],[2,\"item 2\"],[3,\"item 3\"");
        }
    }

    @Test
    void mysqlWithScriptAndJarFromDbeaverIsQueryable() {
        E2ELayout layout = layoutWithConnections();
        layout.dbeaver().downloaded("mysql", "mysql8", TestDrivers.MYSQL_DRIVER_CLASS, List.of(TestDrivers.mysql())).write();
        layout.databaseFolder("mysql").withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            JsonNode connection = server.connection(MYSQL);

            assertThat(connection.path("driverSource").asString()).isEqualTo("DBEAVER");
            assertThat(connection.path("dialect").asString()).isEqualTo("SCRIPT");
            assertThat(server.query(MYSQL, List.of("SELECT COUNT(*) FROM e2e_items")).firstRowsJson()).isEqualTo(String.valueOf(ITEM_COUNT));
        }
    }

    @Test
    void mysqlScriptConvertsADriverSpecificType() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.query(MYSQL, List.of("SELECT founded FROM e2e_years")).firstRowsJson()).isEqualTo("2024");
        }
    }

    @Test
    void mysqlExampleClassifiesMissingTablesAndColumns() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            ToolResult result = server.query(MYSQL, List.of("SELECT * FROM e2e_missing", "SELECT missing_column FROM e2e_items", "SELECT LOAD_FILE('/etc/passwd')"));

            assertThat(List.of(result.errorKind(0), result.errorKind(1), result.errorKind(2))).containsExactly("UNKNOWN_IDENTIFIER", "UNKNOWN_IDENTIFIER", "REJECTED");
        }
    }

    @Test
    void mysqlScriptForbiddenFunctionsAreRejected() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.query(MYSQL, List.of("SELECT GET_LOCK('e2e', 1)")).errorKind(0)).isEqualTo("REJECTED");
        }
    }

    @Test
    void brokenScriptMakesOnlyThatDatabaseUnavailable() {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withScript("broken");

        try (McpServer server = McpServer.start(layout)) {
            JsonNode broken = server.connection(MYSQL);

            assertThat(broken.path("available").asBoolean()).isFalse();
            assertThat(broken.path("unavailableReason").asString()).isEqualTo("SCRIPT_ERROR");
            assertThat(server.connection(POSTGRES).path("available").asBoolean()).isTrue();
            assertThat(server.query(POSTGRES, List.of("SELECT 1")).firstRowsJson()).isEqualTo("1");
            assertThat(server.query(MYSQL, List.of(SELECT_ITEMS)).error()).isTrue();
        }
    }

    @Test
    void scriptOverridingOfficialPostgresDelegatesAndIsReported() {
        E2ELayout layout = layoutWithConnections();
        layout.dbeaver().write();
        layout.databaseFolder("postgresql").withScript("postgres-override");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.connection(POSTGRES).path("dialect").asString()).isEqualTo("SCRIPT");
            assertThat(server.connection(POSTGRES).path("driverSource").asString()).isEqualTo("EMBEDDED");
            assertThat(server.query(POSTGRES, List.of(ADVISORY_LOCK)).errorKind(0)).isEqualTo("REJECTED");
            assertThat(server.query(POSTGRES, List.of("SHOW default_transaction_read_only")).firstRowsJson()).isEqualTo("\"on\"");
        }
    }

    @Test
    void scriptReplacingOfficialPostgresDropsItsForbiddenFunctions() {
        E2ELayout layout = layoutWithConnections();
        layout.dbeaver().write();
        layout.databaseFolder("postgresql").withScript("postgres-replacement");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.connection(POSTGRES).path("dialect").asString()).isEqualTo("SCRIPT");
            assertThat(server.query(POSTGRES, List.of(ADVISORY_LOCK)).firstRowsJson()).isEqualTo("true");
        }
    }

    @Test
    void databaseRestartBetweenCallsIsRecovered() throws SQLException {
        E2ELayout layout = layoutWithMysqlBuiltIn();
        layout.databaseFolder("mysql").withDriver(TestDrivers.mysql()).withExample("mysql");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.query(MYSQL, List.of(SELECT_ITEMS)).error()).isFalse();

            restartMysql();

            ToolResult afterRestart = server.query(MYSQL, List.of(SELECT_ITEMS));
            assertThat(afterRestart.result(0).has("error")).as(afterRestart.text()).isFalse();
            assertThat(afterRestart.result(0).path("rows").size()).isEqualTo(ITEM_COUNT);
        }
    }

    private E2ELayout layoutWithMysqlBuiltIn() {
        E2ELayout layout = layoutWithConnections();
        layout.dbeaver().builtIn("mysql", "mysql8", TestDrivers.MYSQL_DRIVER_CLASS).write();
        return layout;
    }

    private E2ELayout layoutWithConnections() {
        E2ELayout layout = E2ELayout.create();
        DbeaverWorkspaceFixture workspace = layout.workspace();
        ProjectFixture project = workspace.project("General");
        project.connection("mysql-1").name(MYSQL).provider("mysql").driver("mysql8")
                .url(mysql.getJdbcUrl()).user(mysql.getUsername()).password(mysql.getPassword());
        project.connection("pg-1").name(POSTGRES).provider("postgresql").driver("postgres-jdbc")
                .host(postgres.getHost()).port(String.valueOf(postgres.getFirstMappedPort())).database(postgres.getDatabaseName())
                .user(postgres.getUsername()).password(postgres.getPassword());
        workspace.write();
        return layout;
    }

    private void restartMysql() throws SQLException {
        mysql.getDockerClient().restartContainerCmd(mysql.getContainerId()).exec();
        mysql.createConnection("").close();
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

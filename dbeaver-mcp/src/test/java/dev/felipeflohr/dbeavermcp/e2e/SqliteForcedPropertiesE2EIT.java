package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.TestDrivers;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqliteForcedPropertiesE2EIT {

    private static final String CONNECTION = "local-file";

    @Test
    void exampleScriptForcesOpenModeAndClassifiesErrors() throws SQLException {
        E2ELayout layout = E2ELayout.create();
        String url = "jdbc:sqlite:" + createDatabase(layout.root().resolve("numbers.db"));
        DbeaverWorkspaceFixture workspace = layout.workspace();
        workspace.project("General").connection("sqlite-1").name(CONNECTION).provider("generic").driver("sqlite_jdbc").url(url);
        workspace.write();
        layout.dbeaver().builtIn("generic", "sqlite_jdbc", TestDrivers.SQLITE_DRIVER_CLASS).write();
        layout.databaseFolder("generic/sqlite_jdbc").withDriver(TestDrivers.sqlite()).withExample("sqlite");

        try (McpServer server = McpServer.start(layout)) {
            assertThat(server.connection(CONNECTION).path("dialect").asString()).isEqualTo("SCRIPT");
            assertThat(server.query(CONNECTION, List.of("SELECT n FROM numbers ORDER BY n")).firstRowsJson()).isEqualTo("1],[2],[3");
            assertThat(server.query(CONNECTION, List.of("SELECT * FROM missing")).errorKind(0)).isEqualTo("UNKNOWN_IDENTIFIER");
        }
        assertThatThrownBy(() -> createTableWithTheForcedProperties(url)).isInstanceOf(SQLException.class);
    }

    private static Path createDatabase(Path file) throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement()
        ) {
            statement.execute("CREATE TABLE numbers (n INTEGER)");
            statement.execute("INSERT INTO numbers VALUES (1), (2), (3)");
        }
        return file;
    }

    private static void createTableWithTheForcedProperties(String url) throws SQLException {
        Properties forced = new Properties();
        forced.setProperty("open_mode", "1");
        try (Connection connection = DriverManager.getConnection(url, forced);
             Statement statement = connection.createStatement()
        ) {
            statement.execute("CREATE TABLE intruder (x INTEGER)");
        }
    }
}

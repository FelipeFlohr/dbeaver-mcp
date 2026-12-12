package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import io.quarkiverse.mcp.server.test.McpAssured;
import io.quarkiverse.mcp.server.test.McpAssured.McpStdioTestClient;
import org.testcontainers.containers.JdbcDatabaseContainer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

public final class E2ESupport implements AutoCloseable {

    public static final String CONNECTION_NAME = "e2e";
    public static final int ITEM_COUNT = 25;

    private static final Path E2E_ROOT = Path.of("target", "e2e").toAbsolutePath();

    private final JdbcDatabaseContainer<?> container;
    private final McpStdioTestClient client;

    private E2ESupport(JdbcDatabaseContainer<?> container, McpStdioTestClient client) {
        this.container = container;
        this.client = client;
    }

    public static E2ESupport start(E2EDatabase database) {
        JdbcDatabaseContainer<?> container = database.newContainer();
        container.start();
        createSchema(database, container);
        Path root = writeWorkspace(database, container);
        McpStdioTestClient client = McpAssured.newStdioClient()
                .setEnvironment(environment(root))
                .build()
                .connect();
        return new E2ESupport(container, client);
    }

    public ToolResult listConnections() {
        return call("list_available_connections", Map.of());
    }

    public ToolResult query(List<String> statements) {
        return query(statements, null, null);
    }

    public ToolResult query(List<String> statements, Integer timeoutInSeconds, Integer maxRows) {
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("connectionName", CONNECTION_NAME);
        arguments.put("statements", statements);
        if (timeoutInSeconds != null) {
            arguments.put("timeoutInSeconds", timeoutInSeconds);
        }
        if (maxRows != null) {
            arguments.put("maxRows", maxRows);
        }
        return call("execute_read_only_query", arguments);
    }

    public long count(String sql) {
        try (Connection connection = container.createConnection("");
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)
        ) {
            resultSet.next();
            return resultSet.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("Admin count failed: " + sql, e);
        }
    }

    @Override
    public void close() {
        client.disconnect();
        container.stop();
    }

    private ToolResult call(String tool, Map<String, Object> arguments) {
        AtomicReference<ToolResponse> response = new AtomicReference<>();
        client.when().toolsCall(tool, arguments, response::set).thenAssertResults();
        ToolResponse toolResponse = response.get();
        return new ToolResult(toolResponse.isError(), ((TextContent) toolResponse.firstContent()).text());
    }

    private static void createSchema(E2EDatabase database, JdbcDatabaseContainer<?> container) {
        try (Connection connection = container.createConnection("")) {
            execute(connection, database.createItemsTable());
            database.typesSetup().forEach(sql -> execute(connection, sql));
            insertItems(connection);
            Thread.sleep(database.settleAfterSchemaCreation());
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot create the E2E schema", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void execute(Connection connection, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Admin statement failed: " + sql, e);
        }
    }

    private static void insertItems(Connection connection) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO e2e_items (id, name) VALUES (?, ?)")) {
            for (int id = 1; id <= ITEM_COUNT; id++) {
                insert.setInt(1, id);
                insert.setString(2, "item " + id);
                insert.executeUpdate();
            }
        }
    }

    private static Path writeWorkspace(E2EDatabase database, JdbcDatabaseContainer<?> container) {
        Path root = createRoot();
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(root.resolve("workspace"));
        ConnectionFixture connection = workspace.project("General").connection("e2e-1")
                .name(CONNECTION_NAME)
                .provider(database.provider())
                .driver(database.driver())
                .user(container.getUsername())
                .password(container.getPassword());
        database.describe(connection, container);
        workspace.write();
        return root;
    }

    private static Path createRoot() {
        try {
            Files.createDirectories(E2E_ROOT);
            return Files.createTempDirectory(E2E_ROOT, "run-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, String> environment(Path root) {
        return Map.of(
                "DBEAVERMCP_DBEAVER_WORKSPACE_DIR", root.resolve("workspace").toString(),
                "DBEAVERMCP_INSTALL_DIR", root.resolve("install").toString(),
                "DBEAVERMCP_DBEAVER_DRIVERS_FILE", root.resolve("dbeaver/drivers.xml").toString(),
                "DBEAVERMCP_DBEAVER_DRIVERS_HOME", root.resolve("dbeaver/drivers").toString(),
                "DBEAVERMCP_DBEAVER_HOME", root.resolve("dbeaver/home").toString()
        );
    }
}

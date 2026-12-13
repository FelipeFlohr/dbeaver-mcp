package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;

public final class E2ESupport implements AutoCloseable {

    public static final String CONNECTION_NAME = "e2e";
    public static final int ITEM_COUNT = 25;

    private final E2EDatabase database;
    private final JdbcDatabaseContainer<?> container;
    private final McpServer server;

    private E2ESupport(E2EDatabase database, JdbcDatabaseContainer<?> container, McpServer server) {
        this.database = database;
        this.container = container;
        this.server = server;
    }

    public static E2ESupport start(E2EDatabase database) {
        return start(database, E2ERoute.DIRECT);
    }

    public static E2ESupport start(E2EDatabase database, E2ERoute route) {
        JdbcDatabaseContainer<?> container = database.newContainer();
        route.prepare(container);
        container.start();
        createSchema(database, container);
        return new E2ESupport(database, container, McpServer.start(layout(database, container, route)));
    }

    public static E2ELayout layoutFor(E2EDatabase database, JdbcDatabaseContainer<?> container) {
        return layout(database, container, E2ERoute.DIRECT);
    }

    public ToolResult listConnections() {
        return server.listConnections();
    }

    public ToolResult query(List<String> statements) {
        return server.query(CONNECTION_NAME, statements);
    }

    public ToolResult query(List<String> statements, Integer timeoutInSeconds, Integer maxRows) {
        return server.query(CONNECTION_NAME, statements, timeoutInSeconds, maxRows);
    }

    public long count(String sql) {
        try (Connection connection = adminConnection(database, container);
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
        server.close();
        container.stop();
    }

    public static void execute(Connection connection, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Admin statement failed: " + sql, e);
        }
    }

    public static void insertItems(Connection connection, int count) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO e2e_items (id, name) VALUES (?, ?)")) {
            for (int id = 1; id <= count; id++) {
                insert.setInt(1, id);
                insert.setString(2, "item " + id);
                insert.executeUpdate();
            }
        }
    }

    private static Connection adminConnection(E2EDatabase database, JdbcDatabaseContainer<?> container) throws SQLException {
        Properties properties = new Properties();
        properties.putAll(database.adminProperties());
        properties.setProperty("user", container.getUsername());
        properties.setProperty("password", container.getPassword());
        return DriverManager.getConnection(container.getJdbcUrl(), properties);
    }

    private static void createSchema(E2EDatabase database, JdbcDatabaseContainer<?> container) {
        try (Connection connection = adminConnection(database, container)) {
            execute(connection, database.createItemsTable());
            database.typesSetup().forEach(sql -> execute(connection, sql));
            insertItems(connection, ITEM_COUNT);
            Thread.sleep(database.settleAfterSchemaCreation());
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot create the E2E schema", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static E2ELayout layout(E2EDatabase database, JdbcDatabaseContainer<?> container, E2ERoute route) {
        E2ELayout layout = E2ELayout.create();
        writeWorkspace(layout, database, container, route);
        layout.dbeaver().write();
        return layout;
    }

    private static void writeWorkspace(E2ELayout layout, E2EDatabase database, JdbcDatabaseContainer<?> container, E2ERoute route) {
        DbeaverWorkspaceFixture workspace = layout.workspace();
        ConnectionFixture connection = workspace.project("General").connection("e2e-1")
                .name(CONNECTION_NAME)
                .provider(database.provider())
                .driver(database.driver())
                .user(container.getUsername())
                .password(container.getPassword());
        database.describe(connection, container);
        route.route(connection, database);
        workspace.write();
    }
}

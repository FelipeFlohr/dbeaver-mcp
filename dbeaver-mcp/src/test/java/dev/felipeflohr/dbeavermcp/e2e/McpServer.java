package dev.felipeflohr.dbeavermcp.e2e;

import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import io.quarkiverse.mcp.server.test.McpAssured;
import io.quarkiverse.mcp.server.test.McpAssured.McpStdioTestClient;
import tools.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.StreamSupport;

public final class McpServer implements AutoCloseable {

    private final McpStdioTestClient client;

    private McpServer(McpStdioTestClient client) {
        this.client = client;
    }

    public static McpServer start(E2ELayout layout) {
        return new McpServer(McpAssured.newStdioClient()
                .setEnvironment(layout.environment())
                .build()
                .connect());
    }

    public static McpServer startIn(Path workingDirectory, Map<String, String> environment) {
        return new McpServer(McpAssured.newStdioClient()
                .setWorkingDirectory(workingDirectory)
                .setEnvironment(environment)
                .build()
                .connect());
    }

    public ToolResult listConnections() {
        return call("list_available_connections", Map.of());
    }

    public JsonNode connection(String connectionName) {
        JsonNode connections = listConnections().json().path("connections");
        return StreamSupport.stream(connections.spliterator(), false)
                .filter(connection -> connectionName.equals(connection.path("connectionName").asString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No connection " + connectionName + " in " + connections));
    }

    public ToolResult query(String connectionName, List<String> statements) {
        return query(connectionName, statements, null, null);
    }

    public ToolResult query(String connectionName, List<String> statements, Integer timeoutInSeconds, Integer maxRows) {
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("connectionName", connectionName);
        arguments.put("statements", statements);
        if (timeoutInSeconds != null) {
            arguments.put("timeoutInSeconds", timeoutInSeconds);
        }
        if (maxRows != null) {
            arguments.put("maxRows", maxRows);
        }
        return call("execute_read_only_query", arguments);
    }

    @Override
    public void close() {
        client.disconnect();
    }

    private ToolResult call(String tool, Map<String, Object> arguments) {
        AtomicReference<ToolResponse> response = new AtomicReference<>();
        client.when().toolsCall(tool, arguments, response::set).thenAssertResults();
        ToolResponse toolResponse = response.get();
        return new ToolResult(toolResponse.isError(), ((TextContent) toolResponse.firstContent()).text());
    }
}

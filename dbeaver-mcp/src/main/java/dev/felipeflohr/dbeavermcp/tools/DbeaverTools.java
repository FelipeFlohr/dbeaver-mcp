package dev.felipeflohr.dbeavermcp.tools;

import dev.felipeflohr.dbeavermcp.catalog.ConnectionCatalog;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolResponse;
import jakarta.inject.Inject;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public class DbeaverTools {

    private final ConnectionCatalog catalog;
    private final ObjectMapper json;

    @Inject
    public DbeaverTools(ConnectionCatalog catalog, ObjectMapper json) {
        this.catalog = catalog;
        this.json = json;
    }

    @Tool(name = "list_available_connections", description = """
            Lists every DBeaver connection from every project and whether it can be queried. \
            Pass a connection's connectionName to execute_read_only_query. \
            Unavailable connections carry unavailableReason and a detail explaining how to fix them.""")
    String listAvailableConnections() {
        List<ConnectionListing> listings = catalog.list().stream().map(ConnectionListing::of).toList();
        return json.writeValueAsString(new ConnectionListings(listings));
    }

    @Tool(name = "execute_read_only_query", description = "Runs read-only statements on a DBeaver connection.")
    ToolResponse executeReadOnlyQuery(
            @ToolArg(description = "The connectionName returned by list_available_connections.") String connectionName,
            @ToolArg(description = "One SQL statement per item.") List<String> statements,
            @ToolArg(description = "Timeout per statement, in seconds.", required = false) Integer timeoutInSeconds,
            @ToolArg(description = "Maximum rows returned per statement.", required = false) Integer maxRows
    ) {
        throw new UnsupportedOperationException("not implemented yet");
    }
}

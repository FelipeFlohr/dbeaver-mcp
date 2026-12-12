package dev.felipeflohr.dbeavermcp.tools;

import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolResponse;

import java.util.List;

public class DbeaverTools {

    @Tool(name = "list_available_connections", description = "Lists the DBeaver connections and whether each one can be queried.")
    ToolResponse listAvailableConnections() {
        throw new UnsupportedOperationException("not implemented yet");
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

package dev.felipeflohr.dbeavermcp.tools;

import dev.felipeflohr.dbeavermcp.catalog.ConnectionCatalog;
import dev.felipeflohr.dbeavermcp.catalog.UnknownConnectionException;
import dev.felipeflohr.dbeavermcp.query.QueryRequestException;
import dev.felipeflohr.dbeavermcp.query.QueryService;
import dev.felipeflohr.dbeavermcp.query.ResultEncoder;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.Tool.Annotations;
import io.quarkiverse.mcp.server.ToolArg;
import io.quarkiverse.mcp.server.ToolResponse;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.inject.Inject;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public class DbeaverTools {

    private final ConnectionCatalog catalog;
    private final QueryService queries;
    private final ResultEncoder encoder;
    private final ObjectMapper json;

    @Inject
    public DbeaverTools(ConnectionCatalog catalog, QueryService queries, ResultEncoder encoder, ObjectMapper json) {
        this.catalog = catalog;
        this.queries = queries;
        this.encoder = encoder;
        this.json = json;
    }

    @RunOnVirtualThread
    @Tool(name = "list_available_connections", annotations = @Annotations(
            title = "List DBeaver connections",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false
    ), description = """
            Lists every DBeaver connection from every project and whether it can be queried. \
            Pass a connection's connectionName to execute_read_only_query. \
            Unavailable connections carry unavailableReason and a detail explaining how to fix them.""")
    String listAvailableConnections() {
        List<ConnectionListing> listings = catalog.list().stream().map(ConnectionListing::of).toList();
        return json.writeValueAsString(new ConnectionListings(listings));
    }

    @RunOnVirtualThread
    @Tool(name = "execute_read_only_query", annotations = @Annotations(
            title = "Run read-only SQL",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = true
    ), description = """
            Runs read-only SQL statements on a DBeaver connection and returns one result per statement, in order. \
            Put exactly one statement in each item of statements; text with several statements separated by ';' is rejected. \
            Each statement returns at most 200 rows unless maxRows says otherwise; when more rows exist, truncated is true. \
            Values longer than 65536 characters (or bytes) are cut to that length by default, and truncatedValues counts them. \
            A statement that fails or is rejected reports an error and the following statements still run. \
            Each call opens its own connection and closes it before answering. \
            The whole call, connecting included, has a time limit of 30 seconds by default; \
            statements still waiting when it runs out are not run and report a TIMEOUT error.""")
    ToolResponse executeReadOnlyQuery(
            @ToolArg(description = "The connectionName returned by list_available_connections.") String connectionName,
            @ToolArg(description = "SQL statements, one per item, run in order.") List<String> statements,
            @ToolArg(description = "Time limit for the whole call, in seconds. Default 30, which is also the maximum unless the server is configured otherwise.", required = false) Integer timeoutInSeconds,
            @ToolArg(description = "Maximum rows returned per statement. Default 200.", required = false) Integer maxRows
    ) {
        try {
            return ToolResponse.success(encoder.encode(queries.execute(catalog.get(connectionName), statements, timeoutInSeconds, maxRows)));
        } catch (UnknownConnectionException | QueryRequestException e) {
            return ToolResponse.error(e.getMessage());
        } catch (RuntimeException e) {
            return ToolResponse.error("Unexpected failure: " + e);
        }
    }
}

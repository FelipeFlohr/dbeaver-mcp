package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.config.McpSettings;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Failure;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Rows;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbpeek.api.Column;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import dev.felipeflohr.dbpeek.api.QueryExecutionException;
import dev.felipeflohr.dbpeek.api.QueryLimits;
import dev.felipeflohr.dbpeek.api.QueryRejectedException;
import dev.felipeflohr.dbpeek.api.QueryResult;
import dev.felipeflohr.dbpeek.api.ReadOnlyConnection;
import dev.felipeflohr.dbpeek.api.Row;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

@ApplicationScoped
public class QueryService {

    private static final String CONNECTION_FAILURE = "CONNECTION";
    private static final String REJECTED = "REJECTED";
    private static final String TIMEOUT = "TIMEOUT";
    private static final String UNEXPECTED_FAILURE = "OTHER";

    private final PerCallConnections connections;
    private final McpSettings.Query settings;

    @Inject
    public QueryService(PerCallConnections connections, McpSettings settings) {
        this(connections, settings.query());
    }

    public QueryService(PerCallConnections connections, McpSettings.Query settings) {
        this.connections = connections;
        this.settings = settings;
    }

    public QueryResponse execute(
            ResolvedConnection connection,
            @Nullable List<String> statements,
            @Nullable Integer timeoutSeconds,
            @Nullable Integer maxRows
    ) throws QueryRequestException {
        List<String> checkedStatements = checkedStatements(statements);
        Duration timeLimit = timeLimit(timeoutSeconds);
        int rowLimit = rowLimit(maxRows);
        if (connection.availability() instanceof Unavailable unavailable) {
            throw new QueryRequestException("Connection " + connection.displayName() + " is unavailable ("
                    + unavailable.reason() + "): " + unavailable.detail());
        }
        Deadline deadline = Deadline.after(timeLimit);
        return connections.withConnection(connection, deadline, readOnly -> new QueryResponse(
                checkedStatements.stream().map(sql -> run(readOnly, sql, deadline, rowLimit)).toList()
        ));
    }

    private List<String> checkedStatements(@Nullable List<String> statements) throws QueryRequestException {
        if (statements == null || statements.isEmpty()) {
            throw new QueryRequestException("statements must contain at least one SQL statement");
        }
        if (statements.size() > settings.maxStatements()) {
            throw new QueryRequestException("statements accepts at most " + settings.maxStatements()
                    + " statements per call, got " + statements.size());
        }
        for (int index = 0; index < statements.size(); index++) {
            String statement = statements.get(index);
            if (statement == null || statement.isBlank()) {
                throw new QueryRequestException("statements[" + index + "] is empty; every item must hold one SQL statement");
            }
        }
        return statements;
    }

    private Duration timeLimit(@Nullable Integer timeoutSeconds) throws QueryRequestException {
        int timeout = Objects.requireNonNullElse(timeoutSeconds, settings.timeoutSeconds());
        if (timeout < 1 || timeout > settings.timeoutSeconds()) {
            throw new QueryRequestException("timeoutInSeconds must be between 1 and " + settings.timeoutSeconds() + ", got " + timeout);
        }
        return Duration.ofSeconds(timeout);
    }

    private int rowLimit(@Nullable Integer maxRows) throws QueryRequestException {
        int rows = Objects.requireNonNullElse(maxRows, settings.defaultMaxRows());
        if (rows < 1 || rows > settings.maxRowsCeiling()) {
            throw new QueryRequestException("maxRows must be between 1 and " + settings.maxRowsCeiling() + ", got " + rows);
        }
        return rows;
    }

    private StatementResult run(ReadOnlyConnection connection, String sql, Deadline deadline, int rowLimit) {
        Duration remaining = deadline.remaining();
        if (remaining.isZero()) {
            return new Failure(TIMEOUT, "Not run: " + deadline.limitReachedBefore("this statement"), null);
        }
        try {
            return rows(connection.query(sql, new QueryLimits(remaining, rowLimit, settings.maxValueLength())), rowLimit);
        } catch (QueryRejectedException e) {
            return new Failure(REJECTED, e.reason(), e.layer().name());
        } catch (QueryExecutionException e) {
            return new Failure(e.kind().name(), e.getMessage(), null);
        } catch (ConnectionException e) {
            return new Failure(CONNECTION_FAILURE, e.getMessage(), null);
        } catch (RuntimeException | LinkageError e) {
            return new Failure(UNEXPECTED_FAILURE, e.toString(), null);
        }
    }

    private static Rows rows(QueryResult result, int rowLimit) {
        return new Rows(
                result.columns().stream().map(Column::name).toList(),
                result.rows().stream().map(Row::values).toList(),
                result.truncated(),
                rowLimit,
                result.truncatedValues() == 0 ? null : result.truncatedValues()
        );
    }
}

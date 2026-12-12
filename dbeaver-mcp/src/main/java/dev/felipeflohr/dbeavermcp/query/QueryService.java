package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.config.McpSettings;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Failure;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Rows;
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
    private static final String UNEXPECTED_FAILURE = "OTHER";

    private final ConnectionPool pool;
    private final McpSettings.Query settings;

    @Inject
    public QueryService(ConnectionPool pool, McpSettings settings) {
        this(pool, settings.query());
    }

    public QueryService(ConnectionPool pool, McpSettings.Query settings) {
        this.pool = pool;
        this.settings = settings;
    }

    public QueryResponse execute(
            ResolvedConnection connection,
            @Nullable List<String> statements,
            @Nullable Integer timeoutSeconds,
            @Nullable Integer maxRows
    ) throws QueryRequestException {
        List<String> checkedStatements = checkedStatements(statements);
        QueryLimits limits = limits(timeoutSeconds, maxRows);
        if (connection.availability() instanceof Unavailable unavailable) {
            throw new QueryRequestException("Connection " + connection.displayName() + " is unavailable ("
                    + unavailable.reason() + "): " + unavailable.detail());
        }
        return pool.withConnection(connection, readOnly -> new QueryResponse(
                checkedStatements.stream().map(sql -> run(readOnly, sql, limits)).toList()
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

    private QueryLimits limits(@Nullable Integer timeoutSeconds, @Nullable Integer maxRows) throws QueryRequestException {
        int timeout = Objects.requireNonNullElse(timeoutSeconds, settings.defaultTimeoutSeconds());
        int rows = Objects.requireNonNullElse(maxRows, settings.defaultMaxRows());
        if (timeout < 1) {
            throw new QueryRequestException("timeoutInSeconds must be at least 1, got " + timeout);
        }
        if (rows < 1 || rows > settings.maxRowsCeiling()) {
            throw new QueryRequestException("maxRows must be between 1 and " + settings.maxRowsCeiling() + ", got " + rows);
        }
        return new QueryLimits(Duration.ofSeconds(timeout), rows);
    }

    private static StatementResult run(ReadOnlyConnection connection, String sql, QueryLimits limits) {
        try {
            return rows(connection.query(sql, limits), limits);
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

    private static Rows rows(QueryResult result, QueryLimits limits) {
        return new Rows(
                result.columns().stream().map(Column::name).toList(),
                result.rows().stream().map(Row::values).toList(),
                result.truncated(),
                limits.maxRows()
        );
    }
}

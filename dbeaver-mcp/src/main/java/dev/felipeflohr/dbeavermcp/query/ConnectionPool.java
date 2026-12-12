package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbpeek.DbPeek;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import dev.felipeflohr.dbpeek.api.ConnectionSpec;
import dev.felipeflohr.dbpeek.api.Dialect;
import dev.felipeflohr.dbpeek.api.QueryExecutionException;
import dev.felipeflohr.dbpeek.api.QueryLimits;
import dev.felipeflohr.dbpeek.api.QueryResult;
import dev.felipeflohr.dbpeek.api.ReadOnlyConnection;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.sql.Driver;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@ApplicationScoped
public class ConnectionPool implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ConnectionPool.class);
    private static final String CONNECTION_FAILURE_SQL_STATE_CLASS = "08";

    private final Map<PoolKey, PooledConnection> connections = new ConcurrentHashMap<>();

    public <T> T withConnection(ResolvedConnection connection, Function<ReadOnlyConnection, T> work) {
        if (!(connection.availability() instanceof Available available)) {
            throw new IllegalArgumentException("Connection " + connection.displayName() + " is not available");
        }
        CatalogEntry entry = connection.entry();
        PooledConnection pooled = connections.computeIfAbsent(new PoolKey(entry.project(), entry.id()), key -> new PooledConnection());
        synchronized (pooled) {
            pooled.configure(ConnectionConfiguration.of(entry, available), available.driver().driver());
            return work.apply(new ReopeningConnection(pooled));
        }
    }

    @PreDestroy
    @Override
    public void close() {
        connections.values().forEach(pooled -> {
            synchronized (pooled) {
                pooled.closeQuietly();
            }
        });
        connections.clear();
    }

    private static boolean isConnectionLost(QueryExecutionException e) {
        return e.sqlState() != null && e.sqlState().startsWith(CONNECTION_FAILURE_SQL_STATE_CLASS);
    }

    private record PoolKey(
            String project,
            String connectionId
    ) {}

    private static final class PooledConnection {

        private ConnectionConfiguration configuration;
        private Driver driver;
        private ReadOnlyConnection connection;

        private void configure(ConnectionConfiguration wanted, Driver currentDriver) {
            if (!wanted.equals(configuration)) {
                closeQuietly();
                configuration = wanted;
            }
            driver = currentDriver;
        }

        private ReadOnlyConnection current() {
            if (connection == null) {
                connection = DbPeek.open(configuration.spec(), configuration.dialect(), driver);
            }
            return connection;
        }

        private void closeQuietly() {
            if (connection == null) {
                return;
            }
            try {
                connection.close();
            } catch (ConnectionException e) {
                LOG.debugf("Closing a broken connection failed: %s", e.getMessage());
            }
            connection = null;
        }
    }

    private static final class ReopeningConnection implements ReadOnlyConnection {

        private final PooledConnection pooled;
        private RuntimeException openFailure;

        private ReopeningConnection(PooledConnection pooled) {
            this.pooled = pooled;
        }

        @Override
        public QueryResult query(String sql) {
            return query(sql, pooled.configuration.defaultLimits());
        }

        @Override
        public QueryResult query(String sql, QueryLimits limits) {
            ReadOnlyConnection connection = open();
            try {
                return connection.query(sql, limits);
            } catch (ConnectionException e) {
                return retryOnFreshConnection(sql, limits, e);
            } catch (QueryExecutionException e) {
                if (isConnectionLost(e)) {
                    return retryOnFreshConnection(sql, limits, e);
                }
                throw e;
            }
        }

        private QueryResult retryOnFreshConnection(String sql, QueryLimits limits, RuntimeException failure) {
            LOG.infof("Reopening the connection after: %s", failure.getMessage());
            pooled.closeQuietly();
            return open().query(sql, limits);
        }

        private ReadOnlyConnection open() {
            if (openFailure != null) {
                throw openFailure;
            }
            try {
                return pooled.current();
            } catch (RuntimeException e) {
                openFailure = e;
                throw e;
            }
        }

        @Override
        public void close() {
        }
    }

    private record ConnectionConfiguration(
            String url,
            String user,
            String password,
            Map<String, String> properties,
            String driverClassName,
            ClassLoader driverClassLoader,
            Dialect dialect
    ) {

        private static ConnectionConfiguration of(CatalogEntry entry, Available available) {
            return new ConnectionConfiguration(
                    available.url(),
                    available.credentials().user(),
                    available.credentials().password(),
                    entry.properties(),
                    available.driver().className(),
                    available.driver().classLoader(),
                    available.dialect().dialect()
            );
        }

        private ConnectionSpec spec() {
            return ConnectionSpec.builder()
                    .url(url)
                    .username(user)
                    .password(password)
                    .queryTimeout(ConnectionSpec.DEFAULT_QUERY_TIMEOUT)
                    .maxRows(ConnectionSpec.DEFAULT_MAX_ROWS)
                    .properties(properties)
                    .build();
        }

        private QueryLimits defaultLimits() {
            return spec().limits();
        }
    }
}

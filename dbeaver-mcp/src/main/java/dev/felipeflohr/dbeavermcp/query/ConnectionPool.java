package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.SshRoute;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnel;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnels;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import dev.felipeflohr.dbeavermcp.url.TunnelUrl;
import dev.felipeflohr.dbeavermcp.url.UnresolvedUrlException;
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
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.sql.Driver;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@ApplicationScoped
public class ConnectionPool implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ConnectionPool.class);
    private static final String CONNECTION_FAILURE_SQL_STATE_CLASS = "08";

    private final Map<PoolKey, PooledConnection> connections = new ConcurrentHashMap<>();
    private final SshTunnels tunnels;

    @Inject
    public ConnectionPool(SshTunnels tunnels) {
        this.tunnels = tunnels;
    }

    public <T> T withConnection(ResolvedConnection connection, Function<ReadOnlyConnection, T> work) {
        if (!(connection.availability() instanceof Available available)) {
            throw new IllegalArgumentException("Connection " + connection.displayName() + " is not available");
        }
        CatalogEntry entry = connection.entry();
        PooledConnection pooled = connections.computeIfAbsent(new PoolKey(entry.project(), entry.id()), key -> new PooledConnection(tunnels));
        synchronized (pooled) {
            pooled.configure(ConnectionConfiguration.of(entry, available), available.driver().driver(), available.sshRoute().map(SshRoute::tunnelUrl));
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

        private final SshTunnels tunnels;
        private ConnectionConfiguration configuration;
        private Driver driver;
        private Optional<TunnelUrl> tunnelUrl = Optional.empty();
        private SshTunnel tunnel;
        private ReadOnlyConnection connection;

        private PooledConnection(SshTunnels tunnels) {
            this.tunnels = tunnels;
        }

        private void configure(ConnectionConfiguration wanted, Driver currentDriver, Optional<TunnelUrl> currentTunnelUrl) {
            if (!wanted.equals(configuration)) {
                closeQuietly();
                configuration = wanted;
            }
            driver = currentDriver;
            tunnelUrl = currentTunnelUrl;
        }

        private ReadOnlyConnection current() {
            if (tunnel != null && !tunnel.isOpen()) {
                LOG.info("Reopening the SSH tunnel, which was closed");
                closeQuietly();
            }
            if (connection == null) {
                connection = open();
            }
            return connection;
        }

        private ReadOnlyConnection open() {
            try {
                return DbPeek.open(configuration.spec(url()), configuration.dialect(), driver);
            } catch (RuntimeException e) {
                closeQuietly();
                throw e;
            }
        }

        private String url() {
            if (configuration.ssh().isEmpty()) {
                return configuration.url();
            }
            HostAndPort database = configuration.databaseAddress().orElseThrow();
            try {
                tunnel = tunnels.open(configuration.ssh().get(), database.host(), database.port());
                return tunnelUrl.orElseThrow().through(tunnel.localEndpoint());
            } catch (SshTunnelException | UnresolvedUrlException e) {
                closeQuietly();
                throw new ConnectionException(e.getMessage(), e);
            }
        }

        private void closeQuietly() {
            if (connection != null) {
                try {
                    connection.close();
                } catch (ConnectionException e) {
                    LOG.debugf("Closing a broken connection failed: %s", e.getMessage());
                }
                connection = null;
            }
            if (tunnel != null) {
                tunnel.close();
                tunnel = null;
            }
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
            Dialect dialect,
            Optional<SshSettings> ssh,
            Optional<HostAndPort> databaseAddress
    ) {

        private static ConnectionConfiguration of(CatalogEntry entry, Available available) {
            return new ConnectionConfiguration(
                    available.url(),
                    available.credentials().user(),
                    available.credentials().password(),
                    entry.properties(),
                    available.driver().className(),
                    available.driver().classLoader(),
                    available.dialect().dialect(),
                    available.sshRoute().map(SshRoute::settings),
                    available.sshRoute().map(SshRoute::databaseAddress)
            );
        }

        private ConnectionSpec spec() {
            return spec(url);
        }

        private ConnectionSpec spec(String connectionUrl) {
            return ConnectionSpec.builder()
                    .url(connectionUrl)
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

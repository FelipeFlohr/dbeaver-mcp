package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.SshRoute;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnel;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnels;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import dev.felipeflohr.dbeavermcp.url.UnresolvedUrlException;
import dev.felipeflohr.dbpeek.DbPeek;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import dev.felipeflohr.dbpeek.api.QueryLimits;
import dev.felipeflohr.dbpeek.api.QueryResult;
import dev.felipeflohr.dbpeek.api.ReadOnlyConnection;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

@ApplicationScoped
public class PerCallConnections implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(PerCallConnections.class);

    private final SshTunnels tunnels;
    private final ExecutorService connectors = Executors.newVirtualThreadPerTaskExecutor();

    @Inject
    public PerCallConnections(SshTunnels tunnels) {
        this.tunnels = tunnels;
    }

    public <T> T withConnection(ResolvedConnection connection, Deadline deadline, Function<ReadOnlyConnection, T> work) {
        if (!(connection.availability() instanceof Available available)) {
            throw new IllegalArgumentException("Connection " + connection.displayName() + " is not available");
        }
        try (CallConnection call = new CallConnection(ConnectionTarget.of(connection.entry(), available), deadline)) {
            return work.apply(call);
        }
    }

    @PreDestroy
    @Override
    public void close() {
        connectors.shutdownNow();
    }

    private static void closeQuietly(ReadOnlyConnection connection) {
        try {
            connection.close();
        } catch (ConnectionException e) {
            LOG.debugf("Closing a connection failed: %s", e.getMessage());
        }
    }

    private final class CallConnection implements ReadOnlyConnection {

        private final ConnectionTarget target;
        private final Deadline deadline;
        private SshTunnel tunnel;
        private ReadOnlyConnection connection;
        private RuntimeException openFailure;

        private CallConnection(ConnectionTarget target, Deadline deadline) {
            this.target = target;
            this.deadline = deadline;
        }

        @Override
        public QueryResult query(String sql) {
            return query(sql, target.defaultLimits());
        }

        @Override
        public QueryResult query(String sql, QueryLimits limits) {
            return opened().query(sql, limits);
        }

        @Override
        public void close() {
            if (connection != null) {
                closeQuietly(connection);
                connection = null;
            }
            if (tunnel != null) {
                tunnel.close();
                tunnel = null;
            }
        }

        private ReadOnlyConnection opened() {
            if (openFailure != null) {
                throw openFailure;
            }
            if (connection == null) {
                try {
                    connection = openWithinDeadline(url());
                } catch (RuntimeException e) {
                    openFailure = e;
                    close();
                    throw e;
                }
            }
            return connection;
        }

        private String url() {
            failIfTheDeadlinePassed();
            if (target.sshRoute().isEmpty()) {
                return target.url();
            }
            SshRoute route = target.sshRoute().get();
            HostAndPort database = route.databaseAddress();
            try {
                tunnel = tunnels.open(route.settings(), database.host(), database.port(), deadline);
                return route.tunnelUrl().through(tunnel.localEndpoint());
            } catch (SshTunnelException | UnresolvedUrlException e) {
                throw new ConnectionException(e.getMessage(), e);
            }
        }

        private ReadOnlyConnection openWithinDeadline(String url) {
            failIfTheDeadlinePassed();
            CompletableFuture<ReadOnlyConnection> opening = CompletableFuture.supplyAsync(
                    () -> DbPeek.open(target.spec(url), target.dialect(), target.driver()),
                    connectors
            );
            try {
                return opening.get(deadline.remaining().toNanos(), TimeUnit.NANOSECONDS);
            } catch (TimeoutException e) {
                opening.thenAccept(PerCallConnections::closeQuietly);
                throw new ConnectionException("the database did not accept the connection within the " + deadline.describeLimit(), e);
            } catch (ExecutionException e) {
                throw rethrown(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                opening.thenAccept(PerCallConnections::closeQuietly);
                throw new ConnectionException("interrupted while connecting", e);
            }
        }

        private void failIfTheDeadlinePassed() {
            if (deadline.passed()) {
                throw new ConnectionException("the call reached its " + deadline.describeLimit() + " before connecting");
            }
        }

        private static RuntimeException rethrown(Throwable cause) {
            if (cause instanceof RuntimeException runtime) {
                return runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            return new ConnectionException("could not connect: " + cause, cause);
        }
    }
}

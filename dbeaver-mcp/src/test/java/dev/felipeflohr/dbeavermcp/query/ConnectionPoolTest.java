package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.testsupport.FakeConnections;
import dev.felipeflohr.dbeavermcp.testsupport.FakeJdbc;
import dev.felipeflohr.dbeavermcp.testsupport.FakeTunnels;
import dev.felipeflohr.dbeavermcp.testsupport.FakeTunnels.FakeTunnel;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import dev.felipeflohr.dbpeek.api.QueryResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionPoolTest {

    private static final String SQL = "SELECT n FROM numbers";

    private final FakeJdbc driver = new FakeJdbc().answerNumbers(SQL, 3);
    private final FakeTunnels tunnels = new FakeTunnels();
    private final ConnectionPool pool = new ConnectionPool(tunnels);

    @AfterEach
    void closePool() {
        pool.close();
    }

    @Test
    void tunnelIsOpenedFirstAndTheUrlGoesThroughIt() {
        pool.withConnection(FakeConnections.throughSsh(driver, "ssh"), readOnly -> readOnly.query(SQL));

        assertThat(tunnels.opened()).singleElement().extracting(FakeTunnel::target).isEqualTo("db.internal:5432");
        assertThat(driver.connectedUrls()).containsExactly(FakeJdbc.URL + "?via=127.0.0.1:41000");
    }

    @Test
    void droppedTunnelIsReopenedOnTheNextCall() {
        ResolvedConnection connection = FakeConnections.throughSsh(driver, "ssh");
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));
        tunnels.opened().getFirst().drop();

        QueryResult result = pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThat(result.rows()).hasSize(3);
        assertThat(tunnels.opened()).hasSize(2);
        assertThat(driver.connectedUrls()).containsExactly(FakeJdbc.URL + "?via=127.0.0.1:41000", FakeJdbc.URL + "?via=127.0.0.1:41001");
    }

    @Test
    void brokenConnectionReopensTheTunnelAndTheConnectionOnce() {
        ResolvedConnection connection = FakeConnections.throughSsh(driver, "ssh");
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));
        driver.breakOpenConnections();

        pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThat(tunnels.opened()).hasSize(2);
        assertThat(tunnels.opened().getFirst().isOpen()).isFalse();
        assertThat(driver.connectionsOpened()).isEqualTo(2);
    }

    @Test
    void tunnelFailureIsAConnectionFailure() {
        SshHop bastion = new SshHop("bastion", 22, "tunnel", new Password(Optional.of("tunnel-secret")));
        tunnels.failWith(new SshTunnelException(Reason.AUTHENTICATION, 0, bastion, "authentication failed"));

        assertThatThrownBy(() -> pool.withConnection(FakeConnections.throughSsh(driver, "ssh"), readOnly -> readOnly.query(SQL)))
                .isInstanceOf(ConnectionException.class)
                .hasMessageContaining("SSH hop 1 (tunnel@bastion:22): authentication failed");
        assertThat(driver.connectAttempts()).isZero();
    }

    @Test
    void tunnelIsClosedWhenTheDatabaseRefusesTheConnection() {
        ResolvedConnection connection = FakeConnections.throughSsh(driver, "ssh");
        driver.refuseConnections();

        for (int call = 0; call < 2; call++) {
            assertThatThrownBy(() -> pool.withConnection(connection, readOnly -> readOnly.query(SQL))).isInstanceOf(ConnectionException.class);
        }

        assertThat(tunnels.opened()).hasSize(2).noneMatch(FakeTunnel::isOpen);
    }

    @Test
    void tunnelIsClosedOnShutdown() {
        pool.withConnection(FakeConnections.throughSsh(driver, "ssh"), readOnly -> readOnly.query(SQL));

        pool.close();

        assertThat(tunnels.opened()).singleElement().extracting(FakeTunnel::isOpen).isEqualTo(false);
    }

    @Test
    void twoConnectionsToTheSameSshServerHaveIndependentTunnels() {
        ResolvedConnection first = FakeConnections.throughSsh(driver, "first");
        ResolvedConnection second = FakeConnections.throughSsh(driver, "second");
        pool.withConnection(first, readOnly -> readOnly.query(SQL));
        pool.withConnection(second, readOnly -> readOnly.query(SQL));
        tunnels.opened().getFirst().drop();

        pool.withConnection(second, readOnly -> readOnly.query(SQL));

        assertThat(tunnels.opened()).hasSize(2);
        assertThat(tunnels.opened().get(1).isOpen()).isTrue();
        assertThat(tunnels.opened()).extracting(tunnel -> tunnel.localEndpoint().port()).doesNotHaveDuplicates();
    }

    @Test
    void reusesOneConnectionPerDbeaverConnection() {
        ResolvedConnection connection = FakeConnections.available(driver);

        pool.withConnection(connection, readOnly -> readOnly.query(SQL));
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThat(driver.connectionsOpened()).isEqualTo(1);
    }

    @Test
    void brokenConnectionIsReopenedOnce() {
        ResolvedConnection connection = FakeConnections.available(driver);
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));
        driver.breakOpenConnections();

        QueryResult result = pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThat(result.rows()).hasSize(3);
        assertThat(driver.connectionsOpened()).isEqualTo(2);
    }

    @Test
    void connectionThatBreaksAgainAfterReopeningIsReported() {
        ResolvedConnection connection = FakeConnections.available(driver);
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThatThrownBy(() -> pool.withConnection(connection, readOnly -> {
            driver.breakEveryConnection();
            return readOnly.query(SQL);
        })).isInstanceOf(ConnectionException.class);
        assertThat(driver.connectionsOpened()).isEqualTo(2);
    }

    @Test
    void changedConfigurationReopensTheConnection() {
        pool.withConnection(FakeConnections.available(driver, FakeJdbc.URL), readOnly -> readOnly.query(SQL));

        pool.withConnection(FakeConnections.available(driver, FakeJdbc.URL + "?ssl=true"), readOnly -> readOnly.query(SQL));

        assertThat(driver.connectionsOpened()).isEqualTo(2);
    }

    @Test
    void concurrentCallsOnTheSameConnectionAreSerialized() {
        driver.slowStatements(Duration.ofMillis(200));
        ResolvedConnection connection = FakeConnections.available(driver);

        CompletableFuture<QueryResult> first = CompletableFuture.supplyAsync(() -> pool.withConnection(connection, readOnly -> readOnly.query(SQL)));
        CompletableFuture<QueryResult> second = CompletableFuture.supplyAsync(() -> pool.withConnection(connection, readOnly -> readOnly.query(SQL)));

        assertThat(first.join().rows()).hasSize(3);
        assertThat(second.join().rows()).hasSize(3);
        assertThat(driver.mostConcurrentStatements()).isEqualTo(1);
    }

    @Test
    void unavailableConnectionIsRefused() {
        ResolvedConnection unavailable = FakeConnections.unavailable(UnavailableReason.NO_DIALECT, "no dialect");

        assertThatThrownBy(() -> pool.withConnection(unavailable, readOnly -> readOnly.query(SQL)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void closingThePoolClosesTheConnections() {
        ResolvedConnection connection = FakeConnections.available(driver);
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        pool.close();
        pool.withConnection(connection, readOnly -> readOnly.query(SQL));

        assertThat(driver.connectionsOpened()).isEqualTo(2);
    }
}

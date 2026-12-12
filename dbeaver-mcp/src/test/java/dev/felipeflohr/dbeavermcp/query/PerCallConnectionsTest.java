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
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PerCallConnectionsTest {

    private static final String SQL = "SELECT n FROM numbers";
    private static final Duration LIMIT = Duration.ofSeconds(30);
    private static final Duration LATE_CONNECTION_SETTLE = Duration.ofSeconds(5);

    private final FakeJdbc driver = new FakeJdbc().answerNumbers(SQL, 3);
    private final FakeTunnels tunnels = new FakeTunnels();
    private final PerCallConnections connections = new PerCallConnections(tunnels);

    @AfterEach
    void close() {
        connections.close();
    }

    @Test
    void connectionIsClosedAfterTheCall() {
        int rows = connections.withConnection(FakeConnections.available(driver), Deadline.after(LIMIT), readOnly -> readOnly.query(SQL).rows().size());

        assertThat(rows).isEqualTo(3);
        assertThat(driver.connectionsOpened()).isEqualTo(1);
        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void everyCallOpensItsOwnConnection() {
        ResolvedConnection connection = FakeConnections.available(driver);

        connections.withConnection(connection, Deadline.after(LIMIT), readOnly -> readOnly.query(SQL));
        connections.withConnection(connection, Deadline.after(LIMIT), readOnly -> readOnly.query(SQL));

        assertThat(driver.connectionsOpened()).isEqualTo(2);
        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void connectionIsClosedWhenTheWorkFails() {
        assertThatThrownBy(() -> connections.withConnection(FakeConnections.available(driver), Deadline.after(LIMIT), readOnly -> {
            readOnly.query(SQL);
            throw new IllegalStateException("work failed");
        })).hasMessage("work failed");

        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void callThatRunsNoStatementOpensNothing() {
        connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), Deadline.after(LIMIT), readOnly -> null);

        assertThat(driver.connectAttempts()).isZero();
        assertThat(tunnels.opened()).isEmpty();
    }

    @Test
    void tunnelIsOpenedFirstAndTheUrlGoesThroughIt() {
        connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), Deadline.after(LIMIT), readOnly -> readOnly.query(SQL));

        assertThat(tunnels.opened()).singleElement().extracting(FakeTunnel::target).isEqualTo("db.internal:5432");
        assertThat(driver.connectedUrls()).containsExactly(FakeJdbc.URL + "?via=127.0.0.1:41000");
    }

    @Test
    void tunnelIsClosedAfterTheCall() {
        connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), Deadline.after(LIMIT), readOnly -> readOnly.query(SQL));

        assertThat(tunnels.opened()).singleElement().extracting(FakeTunnel::isOpen).isEqualTo(false);
        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void tunnelGetsTheCallDeadline() {
        Deadline deadline = Deadline.after(LIMIT);

        connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), deadline, readOnly -> readOnly.query(SQL));

        assertThat(tunnels.deadlines()).containsExactly(deadline);
    }

    @Test
    void tunnelFailureIsAConnectionFailure() {
        SshHop bastion = new SshHop("bastion", 22, "tunnel", new Password(Optional.of("tunnel-secret")));
        tunnels.failWith(new SshTunnelException(Reason.AUTHENTICATION, 0, bastion, "authentication failed"));

        assertThatThrownBy(() -> connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), Deadline.after(LIMIT), readOnly -> readOnly.query(SQL)))
                .isInstanceOf(ConnectionException.class)
                .hasMessageContaining("SSH hop 1 (tunnel@bastion:22): authentication failed");
        assertThat(driver.connectAttempts()).isZero();
    }

    @Test
    void tunnelIsClosedWhenTheDatabaseRefusesTheConnection() {
        driver.refuseConnections();

        assertThatThrownBy(() -> connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), Deadline.after(LIMIT), readOnly -> readOnly.query(SQL)))
                .isInstanceOf(ConnectionException.class);

        assertThat(tunnels.opened()).singleElement().extracting(FakeTunnel::isOpen).isEqualTo(false);
    }

    @Test
    void failedOpenIsNotRetriedWithinTheSameCall() {
        driver.refuseConnections();

        connections.withConnection(FakeConnections.available(driver), Deadline.after(LIMIT), readOnly -> {
            for (int statement = 0; statement < 3; statement++) {
                assertThatThrownBy(() -> readOnly.query(SQL)).isInstanceOf(ConnectionException.class);
            }
            return null;
        });

        assertThat(driver.connectAttempts()).isEqualTo(1);
    }

    @Test
    void databaseThatDoesNotAnswerWithinTheLimitFailsInTimeAndItsLateConnectionIsClosed() {
        driver.slowConnect(Duration.ofSeconds(1));
        Instant start = Instant.now();

        assertThatThrownBy(() -> connections.withConnection(FakeConnections.available(driver), Deadline.after(Duration.ofMillis(200)), readOnly -> readOnly.query(SQL)))
                .isInstanceOf(ConnectionException.class)
                .hasMessageContaining("time limit");

        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofMillis(800));
        assertThat(lateConnectionsSettled()).isEqualTo(1);
        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void nothingIsOpenedOnceTheLimitHasPassed() throws InterruptedException {
        Deadline deadline = Deadline.after(Duration.ofMillis(1));
        Thread.sleep(20);

        assertThatThrownBy(() -> connections.withConnection(FakeConnections.throughSsh(driver, "ssh"), deadline, readOnly -> readOnly.query(SQL)))
                .isInstanceOf(ConnectionException.class)
                .hasMessageContaining("time limit");
        assertThat(driver.connectAttempts()).isZero();
        assertThat(tunnels.opened()).isEmpty();
    }

    @Test
    void unavailableConnectionIsRefused() {
        ResolvedConnection unavailable = FakeConnections.unavailable(UnavailableReason.NO_DIALECT, "no dialect");

        assertThatThrownBy(() -> connections.withConnection(unavailable, Deadline.after(LIMIT), readOnly -> readOnly.query(SQL)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private int lateConnectionsSettled() {
        Instant giveUp = Instant.now().plus(LATE_CONNECTION_SETTLE);
        while (driver.connectionsOpened() == 0 && Instant.now().isBefore(giveUp)) {
            pause();
        }
        while (driver.connectionsStillOpen() > 0 && Instant.now().isBefore(giveUp)) {
            pause();
        }
        return driver.connectionsOpened();
    }

    private static void pause() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

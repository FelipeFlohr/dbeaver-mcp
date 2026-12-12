package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import dev.felipeflohr.dbeavermcp.testsupport.FakeConnections;
import dev.felipeflohr.dbeavermcp.testsupport.FakeJdbc;
import dev.felipeflohr.dbpeek.api.ConnectionException;
import dev.felipeflohr.dbpeek.api.QueryResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionPoolTest {

    private static final String SQL = "SELECT n FROM numbers";

    private final FakeJdbc driver = new FakeJdbc().answerNumbers(SQL, 3);
    private final ConnectionPool pool = new ConnectionPool();

    @AfterEach
    void closePool() {
        pool.close();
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

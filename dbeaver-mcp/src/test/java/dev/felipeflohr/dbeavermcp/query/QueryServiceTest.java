package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Failure;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Rows;
import dev.felipeflohr.dbeavermcp.testsupport.FakeConnections;
import dev.felipeflohr.dbeavermcp.testsupport.FakeJdbc;
import dev.felipeflohr.dbeavermcp.testsupport.FakeTunnels;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueryServiceTest {

    private static final String NUMBERS = "SELECT n FROM numbers";
    private static final String MANY_NUMBERS = "SELECT n FROM many_numbers";
    private static final String LONG_TEXT = "SELECT t FROM long_text";

    private final FakeJdbc driver = new FakeJdbc().answerNumbers(NUMBERS, 3).answerNumbers(MANY_NUMBERS, 6000);
    private final PerCallConnections connections = new PerCallConnections(new FakeTunnels());
    private final QueryService service = new QueryService(connections, TestQuerySettings.defaults());
    private final ResolvedConnection connection = FakeConnections.available(driver);

    @AfterEach
    void closeConnections() {
        connections.close();
    }

    @Test
    void runsEveryStatementInOrderAndKeepsGoingAfterAFailure() throws QueryRequestException {
        QueryResponse response = service.execute(connection, List.of(NUMBERS, "SELECT * FROM missing", NUMBERS), null, null);

        assertThat(response.results()).hasSize(3);
        assertThat(response.results().get(0)).isInstanceOf(Rows.class);
        assertThat(((Failure) response.results().get(1)).kind()).isEqualTo("OTHER");
        assertThat(((Rows) response.results().get(2)).rows()).containsExactly(List.of(1), List.of(2), List.of(3));
    }

    @Test
    void semicolonSeparatedTextInOneItemIsRejected() throws QueryRequestException {
        QueryResponse response = service.execute(connection, List.of("SELECT n FROM numbers; SELECT n FROM numbers"), null, null);

        Failure failure = (Failure) response.results().getFirst();
        assertThat(failure.kind()).isEqualTo("REJECTED");
        assertThat(failure.rejectedBy()).isEqualTo("LEXICAL");
    }

    @Test
    void writeHiddenInAValidLookingStatementIsRejectedBySyntax() throws QueryRequestException {
        QueryResponse response = service.execute(connection, List.of("SELECT n FROM numbers FOR UPDATE"), null, null);

        Failure failure = (Failure) response.results().getFirst();
        assertThat(failure.kind()).isEqualTo("REJECTED");
        assertThat(failure.rejectedBy()).isEqualTo("SYNTAX");
    }

    @Test
    void defaultRowLimitIs200AndTruncationIsReported() throws QueryRequestException {
        Rows rows = (Rows) service.execute(connection, List.of(MANY_NUMBERS), null, null).results().getFirst();

        assertThat(rows.rows()).hasSize(200);
        assertThat(rows.truncated()).isTrue();
        assertThat(rows.rowLimit()).isEqualTo(200);
        assertThat(rows.columns()).containsExactly("n");
    }

    @Test
    void valuesLongerThanTheConfiguredLimitAreCutAndCounted() throws QueryRequestException {
        driver.answer(LONG_TEXT, List.of("t"), List.of(List.of("abcdefghij"), List.of("abc"), List.of("klmnopqrst")));
        QueryService strict = new QueryService(connections, TestQuerySettings.defaults().withMaxValueLength(5));

        Rows rows = (Rows) strict.execute(connection, List.of(LONG_TEXT), null, null).results().getFirst();

        assertThat(rows.rows()).containsExactly(List.of("abcde"), List.of("abc"), List.of("klmno"));
        assertThat(rows.truncatedValues()).isEqualTo(2);
    }

    @Test
    void rowsWithoutCutValuesDoNotReportTruncatedValues() throws QueryRequestException {
        Rows rows = (Rows) service.execute(connection, List.of(NUMBERS), null, null).results().getFirst();

        assertThat(rows.truncatedValues()).isNull();
    }

    @Test
    void agentCanRaiseTheLimitUpToTheCeiling() throws QueryRequestException {
        Rows rows = (Rows) service.execute(connection, List.of(MANY_NUMBERS), null, 5000).results().getFirst();

        assertThat(rows.rows()).hasSize(5000);
        assertThat(rows.rowLimit()).isEqualTo(5000);
    }

    @Test
    void limitAboveTheCeilingIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, List.of(NUMBERS), null, 5001))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("5000");
    }

    @Test
    void limitBelowOneIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, List.of(NUMBERS), null, 0))
                .isInstanceOf(QueryRequestException.class);
    }

    @Test
    void timeoutBelowOneSecondIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, List.of(NUMBERS), 0, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("timeoutInSeconds");
    }

    @Test
    void timeoutAboveTheConfiguredLimitIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, List.of(NUMBERS), 31, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("timeoutInSeconds")
                .hasMessageContaining("30");
    }

    @Test
    void configuredLimitCanBeRaised() throws QueryRequestException {
        QueryService patient = new QueryService(connections, TestQuerySettings.defaults().withTimeoutSeconds(120));

        assertThat(patient.execute(connection, List.of(NUMBERS), 120, null).results().getFirst()).isInstanceOf(Rows.class);
    }

    @Test
    void statementsLeftWhenTheTimeLimitRunsOutAreNotRun() throws QueryRequestException {
        driver.slowStatements(Duration.ofMillis(600));
        QueryService strict = new QueryService(connections, TestQuerySettings.defaults().withTimeoutSeconds(1));

        QueryResponse response = strict.execute(connection, List.of(NUMBERS, NUMBERS, NUMBERS), null, null);

        assertThat(response.results().getFirst()).isInstanceOf(Rows.class);
        Failure notRun = (Failure) response.results().get(2);
        assertThat(notRun.kind()).isEqualTo("TIMEOUT");
        assertThat(notRun.message()).contains("1-second");
    }

    @Test
    void everyCallOpensAndClosesItsOwnConnection() throws QueryRequestException {
        service.execute(connection, List.of(NUMBERS, NUMBERS), null, null);
        service.execute(connection, List.of(NUMBERS), null, null);

        assertThat(driver.connectionsOpened()).isEqualTo(2);
        assertThat(driver.connectionsStillOpen()).isZero();
    }

    @Test
    void tooManyStatementsIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, Collections.nCopies(51, NUMBERS), null, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("50");
    }

    @Test
    void emptyStatementListIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, List.of(), null, null))
                .isInstanceOf(QueryRequestException.class);
        assertThatThrownBy(() -> service.execute(connection, null, null, null))
                .isInstanceOf(QueryRequestException.class);
    }

    @Test
    void unavailableConnectionIsAToolErrorWithTheReason() {
        ResolvedConnection unavailable = FakeConnections.unavailable(UnavailableReason.NO_DIALECT, "no dialect for mysql/mysql8");

        assertThatThrownBy(() -> service.execute(unavailable, List.of(NUMBERS), null, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("NO_DIALECT")
                .hasMessageContaining("no dialect for mysql/mysql8");
    }

    @Test
    void unreachableDatabaseIsTriedOnceForTheWholeBatch() throws QueryRequestException {
        driver.refuseConnections();

        QueryResponse response = service.execute(connection, List.of(NUMBERS, NUMBERS, NUMBERS), null, null);

        assertThat(response.results()).allSatisfy(result -> assertThat(((Failure) result).kind()).isEqualTo("CONNECTION"));
        assertThat(driver.connectAttempts()).isEqualTo(1);
    }

    @Test
    void nextCallTriesTheUnreachableDatabaseAgain() throws QueryRequestException {
        driver.refuseConnections();
        service.execute(connection, List.of(NUMBERS, NUMBERS), null, null);

        service.execute(connection, List.of(NUMBERS), null, null);

        assertThat(driver.connectAttempts()).isEqualTo(2);
    }

    @Test
    void driverBugWhileConnectingIsReportedPerStatement() throws QueryRequestException {
        driver.failOnConnect(new IllegalStateException("driver bug"));

        QueryResponse response = service.execute(connection, List.of(NUMBERS, NUMBERS), null, null);

        assertThat(response.results()).hasSize(2).allSatisfy(result -> {
            Failure failure = (Failure) result;
            assertThat(failure.kind()).isEqualTo("OTHER");
            assertThat(failure.message()).contains("driver bug");
        });
        assertThat(driver.connectAttempts()).isEqualTo(1);
    }

    @Test
    void missingOrBlankStatementIsAToolError() {
        assertThatThrownBy(() -> service.execute(connection, Arrays.asList(NUMBERS, null), null, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("statements[1]");
        assertThatThrownBy(() -> service.execute(connection, List.of(NUMBERS, "  "), null, null))
                .isInstanceOf(QueryRequestException.class)
                .hasMessageContaining("statements[1]");
    }

    @Test
    void lostConnectionIsAConnectionFailure() throws QueryRequestException {
        driver.breakEveryConnection();

        Failure failure = (Failure) service.execute(connection, List.of(NUMBERS), null, null).results().getFirst();

        assertThat(failure.kind()).isEqualTo("CONNECTION");
    }
}

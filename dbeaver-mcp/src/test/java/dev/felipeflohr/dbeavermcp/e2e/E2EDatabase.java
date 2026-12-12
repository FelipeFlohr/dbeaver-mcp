package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;

import java.time.Duration;
import java.util.List;

public interface E2EDatabase {

    JdbcDatabaseContainer<?> newContainer();

    String provider();

    String driver();

    int internalPort();

    void describe(ConnectionFixture connection, JdbcDatabaseContainer<?> container);

    String createItemsTable();

    List<String> typesSetup();

    String slowQuery();

    List<JsonTypeCase> typeCases();

    default Duration settleAfterSchemaCreation() {
        return Duration.ZERO;
    }
}

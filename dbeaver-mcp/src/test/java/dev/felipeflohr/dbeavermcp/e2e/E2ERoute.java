package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;

public interface E2ERoute {

    E2ERoute DIRECT = new E2ERoute() {};

    default void prepare(JdbcDatabaseContainer<?> container) {
    }

    default void route(ConnectionFixture connection, E2EDatabase database) {
    }
}

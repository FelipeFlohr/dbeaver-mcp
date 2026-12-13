package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.ssh.SshContainers;
import dev.felipeflohr.dbeavermcp.ssh.SshContainers.SshEndpoint;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.testcontainers.containers.JdbcDatabaseContainer;

public record BastionRoute(
        SshContainers containers
) implements E2ERoute {

    private static final String DATABASE_ALIAS = "matrix-db";

    @Override
    public void prepare(JdbcDatabaseContainer<?> container) {
        container.withNetwork(containers.edgeNetwork()).withNetworkAliases(DATABASE_ALIAS);
    }

    @Override
    public void route(ConnectionFixture connection, E2EDatabase database) {
        SshEndpoint bastion = containers.bastion();
        connection.host(DATABASE_ALIAS)
                .port(String.valueOf(database.internalPort()))
                .ssh(bastion.host(), bastion.port(), "PASSWORD")
                .sshUser(SshContainers.USER)
                .sshPassword(SshContainers.PASSWORD);
    }
}

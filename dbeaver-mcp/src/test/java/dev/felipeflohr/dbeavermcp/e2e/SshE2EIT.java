package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.ssh.SshContainers;
import dev.felipeflohr.dbeavermcp.ssh.SshContainers.SshEndpoint;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.DATABASE_PORT;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.EDGE_DATABASE_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.INNER_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.INTERNAL_DATABASE_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.PASSWORD;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.SSH_PORT;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.USER;
import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SshE2EIT {

    private static final String PASSWORD_TUNNEL = "ssh-password";
    private static final String TWO_HOPS = "ssh-two-hops";
    private static final String INDEPENDENT_A = "ssh-independent-a";
    private static final String INDEPENDENT_B = "ssh-independent-b";
    private static final String RESTART_CHECK = "ssh-restart-check";
    private static final String SHUTDOWN_CHECK = "ssh-shutdown-check";
    private static final String SELECT_ONE = "SELECT 1";
    private static final Duration SESSION_SETTLE_TIMEOUT = Duration.ofSeconds(10);

    private SshContainers containers;
    private E2ELayout layout;
    private McpServer server;

    @BeforeAll
    void start() throws Exception {
        containers = SshContainers.start();
        layout = E2ELayout.create();
        Path key = containers.copyKey("ed25519", Files.createTempDirectory(layout.root(), "keys"));
        DbeaverWorkspaceFixture workspace = layout.workspace();
        for (String name : List.of(PASSWORD_TUNNEL, INDEPENDENT_A, INDEPENDENT_B, RESTART_CHECK, SHUTDOWN_CHECK)) {
            throughBastion(database(workspace, name, EDGE_DATABASE_HOST));
        }
        database(workspace, TWO_HOPS, INTERNAL_DATABASE_HOST)
                .ssh(INNER_HOST, SSH_PORT, "PASSWORD").sshUser(USER).sshPassword(PASSWORD)
                .jump(containers.bastion().host(), containers.bastion().port(), USER, "PUBLIC_KEY", key.toString(), null);
        workspace.write();
        layout.dbeaver().write();
        server = McpServer.start(layout);
    }

    @AfterAll
    void stop() {
        if (server != null) {
            server.close();
        }
        if (containers != null) {
            containers.close();
        }
    }

    @Test
    void listShowsSshConnectionAsAvailable() {
        JsonNode passwordTunnel = server.connection(PASSWORD_TUNNEL);
        JsonNode twoHops = server.connection(TWO_HOPS);

        assertThat(passwordTunnel.path("available").asBoolean()).isTrue();
        assertThat(passwordTunnel.path("ssh").asBoolean()).isTrue();
        assertThat(passwordTunnel.path("sshHops").asInt()).isEqualTo(1);
        assertThat(twoHops.path("available").asBoolean()).isTrue();
        assertThat(twoHops.path("sshHops").asInt()).isEqualTo(2);
    }

    @Test
    void queryThroughPasswordTunnel() {
        assertSelectOne(server, PASSWORD_TUNNEL);
    }

    @Test
    void queryThroughTwoHops() {
        assertSelectOne(server, TWO_HOPS);
    }

    @Test
    void writeIsStillRejectedThroughTheTunnel() {
        ToolResult result = server.query(PASSWORD_TUNNEL, List.of("CREATE TABLE intruder (id INTEGER)", "DELETE FROM pg_class"));

        assertThat(List.of(result.errorKind(0), result.errorKind(1))).containsOnly("REJECTED");
    }

    @Test
    void bastionRestartIsRecoveredOnTheNextCall() {
        assertSelectOne(server, RESTART_CHECK);

        containers.restartBastion();

        assertSelectOne(server, RESTART_CHECK);
    }

    @Test
    void twoConnectionsToTheSameSshServerHaveIndependentTunnels() {
        assertSelectOne(server, INDEPENDENT_A);
        int afterFirst = containers.bastionSessions();

        assertSelectOne(server, INDEPENDENT_B);
        assertThat(containers.bastionSessions()).isEqualTo(afterFirst + 1);
        assertSelectOne(server, INDEPENDENT_A);
        assertThat(containers.bastionSessions()).isEqualTo(afterFirst + 1);
    }

    @Test
    void tunnelIsClosedOnShutdown() {
        int before = containers.bastionSessions();
        McpServer second = McpServer.start(layout);
        assertSelectOne(second, SHUTDOWN_CHECK);
        assertThat(containers.bastionSessions()).isEqualTo(before + 1);

        second.close();

        assertThat(sessionsSettledAt(before)).isEqualTo(before);
    }

    private int sessionsSettledAt(int expected) {
        Instant deadline = Instant.now().plus(SESSION_SETTLE_TIMEOUT);
        int sessions = containers.bastionSessions();
        while (sessions != expected && Instant.now().isBefore(deadline)) {
            pause();
            sessions = containers.bastionSessions();
        }
        return sessions;
    }

    private ConnectionFixture database(DbeaverWorkspaceFixture workspace, String name, String host) {
        return workspace.project("General").connection(name)
                .name(name)
                .host(host)
                .port(String.valueOf(DATABASE_PORT))
                .database(containers.databaseName())
                .user(containers.databaseUser())
                .password(containers.databasePassword());
    }

    private void throughBastion(ConnectionFixture connection) {
        SshEndpoint bastion = containers.bastion();
        connection.ssh(bastion.host(), bastion.port(), "PASSWORD").sshUser(USER).sshPassword(PASSWORD);
    }

    private static void assertSelectOne(McpServer mcpServer, String connectionName) {
        ToolResult result = mcpServer.query(connectionName, List.of(SELECT_ONE));

        assertThat(result.error()).as(result.text()).isFalse();
        assertThat(result.result(0).path("rows").path(0).path(0).asInt()).as(result.text()).isEqualTo(1);
    }

    private static void pause() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

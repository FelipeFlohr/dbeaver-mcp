package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshContainers.SshEndpoint;
import dev.felipeflohr.dbeavermcp.testsupport.Waits;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.DATABASE_PORT;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.EDGE_DATABASE_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.condition.OS.LINUX;
import static org.junit.jupiter.api.condition.OS.MAC;

@EnabledOnOs({LINUX, MAC})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SshAgentIT {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(30);
    private static final Duration SOCKET_WAIT = Duration.ofSeconds(5);

    private SshContainers containers;
    private Process agent;
    private Path socket;
    private Path directory;

    @BeforeAll
    void startAgentAndContainers(@TempDir Path temporaryDirectory) throws IOException, InterruptedException {
        directory = temporaryDirectory;
        containers = SshContainers.start();
        socket = directory.resolve("agent.sock");
        agent = new ProcessBuilder("ssh-agent", "-D", "-a", socket.toString()).redirectErrorStream(true).start();
        waitFor(socket);
        Path key = containers.copyKey("ed25519", directory);
        Files.setPosixFilePermissions(key, PosixFilePermissions.fromString("rw-------"));
        ProcessBuilder addKey = new ProcessBuilder("ssh-add", key.toString()).redirectErrorStream(true);
        addKey.environment().put("SSH_AUTH_SOCK", socket.toString());
        Process add = addKey.start();
        add.getOutputStream().close();
        String output = new String(add.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(add.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(add.exitValue()).as(output).isZero();
    }

    @AfterAll
    void stopAgentAndContainers() {
        agent.destroy();
        containers.close();
    }

    @Test
    void agentAuthUsesTheRunningAgent() throws Exception {
        SshAgents agents = new SshAgents(SshAgents.forPlatform(Map.of("SSH_AUTH_SOCK", socket.toString()), false));
        SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(15), agents);
        SshEndpoint bastion = containers.bastion();
        SshSettings settings = new SshSettings(List.of(new SshHop(bastion.host(), bastion.port(), USER, new Agent())));

        try (SshTunnel tunnel = tunnels.open(settings, EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT))) {
            HostAndPort local = tunnel.localEndpoint();
            assertThat(containers.selectOne(local.host(), local.port())).isEqualTo(1);
        }
    }

    @Test
    void noAgentIsUnavailableWithReason() {
        SshAgents agents = new SshAgents(SshAgents.forPlatform(Map.of("SSH_AUTH_SOCK", directory.resolve("missing.sock").toString()), false));

        assertThat(agents.connector()).isEmpty();
    }

    private static void waitFor(Path socket) {
        assertThat(Waits.until(() -> Files.exists(socket), exists -> exists, SOCKET_WAIT)).isTrue();
    }
}

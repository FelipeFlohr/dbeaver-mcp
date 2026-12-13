package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.catalog.SshAuth;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshContainers.SshEndpoint;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.testsupport.FakeAgents;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.DATABASE_PORT;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.EDGE_DATABASE_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.INNER_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.INTERNAL_DATABASE_HOST;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.PASSPHRASE;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.PASSWORD;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.SSH_PORT;
import static dev.felipeflohr.dbeavermcp.ssh.SshContainers.USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SshTunnelsIT {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(30);

    private final SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(15), FakeAgents.none());
    private SshContainers containers;

    @TempDir
    private Path keys;

    @BeforeAll
    void startContainers() {
        containers = SshContainers.start();
    }

    @AfterAll
    void stopContainers() {
        containers.close();
    }

    @Test
    void passwordAuth() throws Exception {
        assertSelectOneThrough(bastion(password(PASSWORD)), EDGE_DATABASE_HOST);
    }

    @Test
    void ed25519KeyWithoutPassphrase() throws Exception {
        assertSelectOneThrough(bastion(key("ed25519", null)), EDGE_DATABASE_HOST);
    }

    @Test
    void rsaKeyWithPassphraseOpenSshFormat() throws Exception {
        assertSelectOneThrough(bastion(key("rsa_openssh", PASSPHRASE)), EDGE_DATABASE_HOST);
    }

    @Test
    void rsaKeyWithPassphrasePemFormat() throws Exception {
        assertSelectOneThrough(bastion(key("rsa_pem", PASSPHRASE)), EDGE_DATABASE_HOST);
    }

    @Test
    void puttyPpkKeyIsReadOrRejectedWithAClearMessage() {
        SshHop hop = bastion(key("rsa.ppk", PASSPHRASE));

        assertThatThrownBy(() -> tunnels.open(settings(hop), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> {
                    assertThat(e.reason()).isEqualTo(Reason.KEY);
                    assertThat(e.hopIndex()).isZero();
                })
                .hasMessageContaining("rsa.ppk")
                .hasMessageContaining("PuTTY")
                .hasMessageContaining("puttygen");
    }

    @Test
    void wrongPasswordNamesTheFailingHop() {
        SshHop inner = new SshHop(INNER_HOST, SSH_PORT, USER, password("not-the-password"));

        assertThatThrownBy(() -> tunnels.open(settings(bastion(password(PASSWORD)), inner), INTERNAL_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> {
                    assertThat(e.reason()).as(e.getMessage()).isEqualTo(Reason.AUTHENTICATION);
                    assertThat(e.hopIndex()).isEqualTo(1);
                })
                .hasMessageContaining("tunnel@inner:22")
                .hasMessageNotContaining("not-the-password");
    }

    @Test
    void wrongPassphraseIsReportedAsKeyProblem() {
        SshHop hop = bastion(key("rsa_openssh", "not-the-passphrase"));

        assertThatThrownBy(() -> tunnels.open(settings(hop), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.KEY))
                .hasMessageContaining("rsa_openssh")
                .hasMessageNotContaining("not-the-passphrase");
    }

    @Test
    void oneJumpServerThenFinalServer() throws Exception {
        SshHop inner = new SshHop(INNER_HOST, SSH_PORT, USER, password(PASSWORD));

        assertSelectOneThrough(settings(bastion(password(PASSWORD)), inner), INTERNAL_DATABASE_HOST);
    }

    @Test
    void jumpServerWithDifferentAuthThanTheFinalServer() throws Exception {
        SshHop inner = new SshHop(INNER_HOST, SSH_PORT, USER, password(PASSWORD));

        assertSelectOneThrough(settings(bastion(key("ed25519", null)), inner), INTERNAL_DATABASE_HOST);
    }

    @Test
    void forwardingRefusedByServerIsReported() {
        SshEndpoint endpoint = containers.noForwarding();
        SshHop hop = new SshHop(endpoint.host(), endpoint.port(), USER, password(PASSWORD));

        assertThatThrownBy(() -> tunnels.open(settings(hop), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.FORWARDING_REFUSED))
                .hasMessageContaining(EDGE_DATABASE_HOST + ":" + DATABASE_PORT);
    }

    @Test
    void localPortIsBoundToLoopbackOnly() throws Exception {
        try (SshTunnel tunnel = tunnels.open(settings(bastion(password(PASSWORD))), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT))) {
            HostAndPort local = tunnel.localEndpoint();
            Optional<InetAddress> outside = nonLoopbackAddress();
            assumeThat(outside).isPresent();

            assertThat(local.host()).isEqualTo("127.0.0.1");
            assertThatThrownBy(() -> connect(outside.get(), local.port())).isInstanceOf(IOException.class);
        }
    }

    @Test
    void closeReleasesTheLocalPort() throws Exception {
        SshTunnel tunnel = tunnels.open(settings(bastion(password(PASSWORD))), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT));
        int port = tunnel.localEndpoint().port();
        assertThat(tunnel.isOpen()).isTrue();

        tunnel.close();

        assertThat(tunnel.isOpen()).isFalse();
        try (ServerSocket socket = new ServerSocket(port, 1, InetAddress.getLoopbackAddress())) {
            assertThat(socket.getLocalPort()).isEqualTo(port);
        }
    }

    @Test
    void databaseTheBastionCannotReachIsANetworkFailure() {
        assertThatThrownBy(() -> tunnels.open(settings(bastion(password(PASSWORD))), INTERNAL_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.NETWORK))
                .hasMessageContaining("cannot reach " + INTERNAL_DATABASE_HOST + ":" + DATABASE_PORT);
    }

    @Test
    void unreachableSshServerIsANetworkFailure() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }
        SshHop hop = new SshHop("127.0.0.1", closedPort, USER, password(PASSWORD));

        assertThatThrownBy(() -> tunnels.open(settings(hop), EDGE_DATABASE_HOST, DATABASE_PORT, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.NETWORK))
                .hasMessageContaining("tunnel@127.0.0.1:" + closedPort);
    }

    private void assertSelectOneThrough(SshHop hop, String databaseHost) throws Exception {
        assertSelectOneThrough(settings(hop), databaseHost);
    }

    private void assertSelectOneThrough(SshSettings settings, String databaseHost) throws Exception {
        try (SshTunnel tunnel = tunnels.open(settings, databaseHost, DATABASE_PORT, Deadline.after(TIME_LIMIT))) {
            HostAndPort local = tunnel.localEndpoint();
            assertThat(containers.selectOne(local.host(), local.port())).isEqualTo(1);
        }
    }

    private SshHop bastion(SshAuth auth) {
        SshEndpoint endpoint = containers.bastion();
        return new SshHop(endpoint.host(), endpoint.port(), USER, auth);
    }

    private Key key(String name, String passphrase) {
        return new Key(containers.copyKey(name, keys), Optional.ofNullable(passphrase));
    }

    private static Password password(String value) {
        return new Password(Optional.of(value));
    }

    private static SshSettings settings(SshHop... hops) {
        return new SshSettings(List.of(hops));
    }

    private static void connect(InetAddress address, int port) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), 2_000);
        }
    }

    private static Optional<InetAddress> nonLoopbackAddress() throws SocketException {
        return NetworkInterface.networkInterfaces()
                .filter(SshTunnelsIT::isUp)
                .flatMap(NetworkInterface::inetAddresses)
                .filter(address -> address instanceof Inet4Address && !address.isLoopbackAddress() && !address.isLinkLocalAddress())
                .findFirst();
    }

    private static boolean isUp(NetworkInterface networkInterface) {
        try {
            return networkInterface.isUp();
        } catch (SocketException e) {
            return false;
        }
    }
}

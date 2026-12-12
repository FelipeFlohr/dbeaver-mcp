package dev.felipeflohr.dbeavermcp.ssh;

import com.github.dockerjava.api.model.ContainerNetwork;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

public final class SshContainers implements AutoCloseable {

    public static final String USER = "tunnel";
    public static final String PASSWORD = "tunnel-password";
    public static final String PASSPHRASE = "key-passphrase";
    public static final String INNER_HOST = "inner";
    public static final String INTERNAL_DATABASE_HOST = "db";
    public static final String EDGE_DATABASE_HOST = "edge-db";
    public static final int SSH_PORT = 22;
    public static final int DATABASE_PORT = 5432;

    private static final String IMAGE = "dbeaver-mcp-test-sshd";
    private static final String NO_FORWARDING_IMAGE = "dbeaver-mcp-test-sshd-no-forwarding";

    private final Network edge = Network.newNetwork();
    private final Network internal = Network.newNetwork();
    private final GenericContainer<?> bastion = sshServer(IMAGE, "yes").withExposedPorts(SSH_PORT);
    private final GenericContainer<?> inner = sshServer(IMAGE, "yes");
    private final GenericContainer<?> noForwarding = sshServer(NO_FORWARDING_IMAGE, "no").withExposedPorts(SSH_PORT);
    private final PostgreSQLContainer database = new PostgreSQLContainer(DockerImageName.parse("postgres").withTag("17"));

    public static SshContainers start() {
        SshContainers containers = new SshContainers();
        containers.startAll();
        return containers;
    }

    public SshEndpoint bastion() {
        return new SshEndpoint(bastion.getHost(), bastion.getMappedPort(SSH_PORT));
    }

    public SshEndpoint noForwarding() {
        return new SshEndpoint(noForwarding.getHost(), noForwarding.getMappedPort(SSH_PORT));
    }

    public Path copyKey(String name, Path directory) {
        Path target = directory.resolve(name);
        bastion.copyFileFromContainer("/keys/" + name, target.toString());
        return target;
    }

    public int selectOne(String host, int port) throws SQLException {
        String url = "jdbc:postgresql://" + host + ":" + port + "/" + database.getDatabaseName();
        try (Connection connection = DriverManager.getConnection(url, database.getUsername(), database.getPassword());
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT 1")
        ) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    @Override
    public void close() {
        List.of(noForwarding, bastion, inner, database).forEach(GenericContainer::stop);
        edge.close();
        internal.close();
    }

    private void startAll() {
        database.withNetwork(internal).withNetworkAliases(INTERNAL_DATABASE_HOST).start();
        joinNetwork(database.getContainerId(), edge, EDGE_DATABASE_HOST);
        inner.withNetwork(internal).start();
        joinNetwork(inner.getContainerId(), edge, INNER_HOST);
        bastion.withNetwork(edge).start();
        noForwarding.withNetwork(edge).start();
    }

    private static void joinNetwork(String containerId, Network network, String alias) {
        DockerClientFactory.instance().client().connectToNetworkCmd()
                .withContainerId(containerId)
                .withNetworkId(network.getId())
                .withContainerNetwork(new ContainerNetwork().withAliases(alias))
                .exec();
    }

    private static GenericContainer<?> sshServer(String imageName, String allowTcpForwarding) {
        ImageFromDockerfile image = new ImageFromDockerfile(imageName, false)
                .withFileFromClasspath("Dockerfile", "ssh/Dockerfile")
                .withBuildArg("ALLOW_TCP_FORWARDING", allowTcpForwarding);
        return new GenericContainer<>(image)
                .waitingFor(Wait.forLogMessage(".*Server listening.*", 1));
    }

    public record SshEndpoint(
            String host,
            int port
    ) {}
}

package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.ssh.SshContainers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SshMatrixE2EIT {

    private SshContainers containers;

    @BeforeAll
    void startBastion() {
        containers = SshContainers.start();
    }

    @AfterAll
    void stopBastion() {
        containers.close();
    }

    Stream<E2EDatabase> databases() {
        return Stream.of(new PostgresE2EDatabase("latest"), OracleE2EDatabase.latest(), FirebirdE2EDatabase.latest());
    }

    @ParameterizedTest
    @MethodSource("databases")
    void selectAndRejectedWriteThroughTheTunnel(E2EDatabase database) {
        try (E2ESupport support = E2ESupport.start(database, new BastionRoute(containers))) {
            assertThat(support.listConnections().json().path("connections").path(0).path("sshHops").asInt()).isEqualTo(1);

            ToolResult select = support.query(List.of("SELECT COUNT(*) FROM e2e_items"));
            ToolResult write = support.query(List.of("INSERT INTO e2e_items (id, name) VALUES (100, 'intruder')"));

            assertThat(select.result(0).path("rows").path(0).path(0).asInt()).as(select.text()).isEqualTo(E2ESupport.ITEM_COUNT);
            assertThat(write.errorKind(0)).as(write.text()).isEqualTo("REJECTED");
        }
    }
}

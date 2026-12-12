package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.testsupport.FakeAgents;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshTunnelsTest {

    @Test
    void agentHopWithoutAgentFailsBeforeConnecting() {
        SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(1), FakeAgents.none());
        SshSettings settings = new SshSettings(List.of(new SshHop("unreachable.invalid", 22, "tunnel", new Agent())));

        assertThatThrownBy(() -> tunnels.open(settings, "db", 5432))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.AUTHENTICATION))
                .hasMessageContaining("no SSH agent");
    }
}

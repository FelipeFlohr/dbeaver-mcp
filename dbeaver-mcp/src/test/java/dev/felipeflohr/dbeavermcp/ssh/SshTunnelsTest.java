package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.testsupport.FakeAgents;
import dev.felipeflohr.dbeavermcp.testsupport.SshKeyFiles;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshTunnelsTest {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(30);

    @TempDir
    private Path keys;

    @Test
    void encryptedPkcs8KeyThatCannotBeDecryptedNamesTheFormat() throws Exception {
        Path key = SshKeyFiles.encryptedPkcs8(keys.resolve("id_rsa_pkcs8"), "key-passphrase");
        SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(1), FakeAgents.none());
        SshSettings settings = new SshSettings(List.of(new SshHop("unreachable.invalid", 22, "tunnel", new Key(key, Optional.of("key-passphrase")))));

        assertThatThrownBy(() -> tunnels.open(settings, "db", 5432, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.KEY))
                .hasMessageContaining("PKCS#8")
                .hasMessageContaining("ssh-keygen -p -f")
                .hasMessageNotContaining("key-passphrase");
    }

    @Test
    void agentHopWithoutAgentFailsBeforeConnecting() {
        SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(1), FakeAgents.none());
        SshSettings settings = new SshSettings(List.of(new SshHop("unreachable.invalid", 22, "tunnel", new Agent())));

        assertThatThrownBy(() -> tunnels.open(settings, "db", 5432, Deadline.after(TIME_LIMIT)))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.AUTHENTICATION))
                .hasMessageContaining("no SSH agent");
    }

    @Test
    void passedDeadlineFailsBeforeConnecting() throws InterruptedException {
        SshTunnels tunnels = new SshTunnels(Duration.ofSeconds(15), FakeAgents.none());
        SshSettings settings = new SshSettings(List.of(new SshHop("unreachable.invalid", 22, "tunnel", new Agent())));
        Deadline deadline = Deadline.after(Duration.ofMillis(1));
        Thread.sleep(20);

        assertThatThrownBy(() -> tunnels.open(settings, "db", 5432, deadline))
                .isInstanceOfSatisfying(SshTunnelException.class, e -> assertThat(e.reason()).isEqualTo(Reason.NETWORK))
                .hasMessageContaining("time limit");
    }
}

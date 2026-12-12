package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.AgentConnector;
import com.jcraft.jsch.AgentProxyException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static dev.felipeflohr.dbeavermcp.testsupport.FakeAgents.connector;
import static org.assertj.core.api.Assertions.assertThat;

class SshAgentsTest {

    @Test
    void firstAvailableCandidateWins() {
        SshAgents agents = new SshAgents(List.of(
                new AgentCandidate("first", () -> connector("first", true)),
                new AgentCandidate("second", () -> connector("second", true))
        ));

        assertThat(agents.connector()).map(AgentConnector::getName).contains("first");
    }

    @Test
    void unavailableOrFailingCandidatesAreSkipped() {
        SshAgents agents = new SshAgents(List.of(
                new AgentCandidate("stopped", () -> connector("stopped", false)),
                new AgentCandidate("broken", () -> {
                    throw new AgentProxyException("no socket");
                }),
                new AgentCandidate("without native library", () -> {
                    throw new NoClassDefFoundError("com/sun/jna/Pointer");
                }),
                new AgentCandidate("running", () -> connector("running", true))
        ));

        assertThat(agents.connector()).map(AgentConnector::getName).contains("running");
    }

    @Test
    void noAgentIsEmpty() {
        SshAgents agents = new SshAgents(List.of(new AgentCandidate("stopped", () -> connector("stopped", false))));

        assertThat(agents.connector()).isEmpty();
        assertThat(agents.isAvailable()).isFalse();
    }

    @Test
    void unixLooksOnlyAtSshAuthSock() {
        assertThat(names(SshAgents.forPlatform(Map.of("SSH_AUTH_SOCK", "/tmp/agent.sock"), false))).containsExactly("SSH_AUTH_SOCK");
        assertThat(SshAgents.forPlatform(Map.of(), false)).isEmpty();
    }

    @Test
    void windowsTriesSshAuthSockThenTheOpenSshPipeThenPageant() {
        assertThat(names(SshAgents.forPlatform(Map.of("SSH_AUTH_SOCK", "\\\\.\\pipe\\custom"), true)))
                .containsExactly("SSH_AUTH_SOCK", "Windows OpenSSH agent", "Pageant");
        assertThat(names(SshAgents.forPlatform(Map.of(), true))).containsExactly("Windows OpenSSH agent", "Pageant");
    }

    @Test
    void blankSshAuthSockIsIgnored() {
        assertThat(SshAgents.forPlatform(Map.of("SSH_AUTH_SOCK", " "), false)).isEmpty();
    }

    private static List<String> names(List<AgentCandidate> candidates) {
        return candidates.stream().map(AgentCandidate::name).toList();
    }
}

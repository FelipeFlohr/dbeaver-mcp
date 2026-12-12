package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.AgentConnector;
import com.jcraft.jsch.AgentProxyException;
import com.jcraft.jsch.PageantConnector;
import com.jcraft.jsch.SSHAgentConnector;
import com.jcraft.jsch.UnixDomainSocketFactory;
import com.jcraft.jsch.WindowsSSHAgentConnector;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class SshAgents {

    private static final Logger LOG = Logger.getLogger(SshAgents.class);
    private static final String SSH_AUTH_SOCK = "SSH_AUTH_SOCK";

    private final List<AgentCandidate> candidates;

    @Inject
    public SshAgents() {
        this(forPlatform(System.getenv(), isWindows()));
    }

    public SshAgents(List<AgentCandidate> candidates) {
        this.candidates = List.copyOf(candidates);
    }

    public static List<AgentCandidate> forPlatform(Map<String, String> environment, boolean windows) {
        List<AgentCandidate> candidates = new ArrayList<>();
        String socket = environment.get(SSH_AUTH_SOCK);
        if (socket != null && !socket.isBlank()) {
            candidates.add(new AgentCandidate(SSH_AUTH_SOCK, () -> windows
                    ? new WindowsSSHAgentConnector(socket)
                    : new SSHAgentConnector(new UnixDomainSocketFactory(), Path.of(socket))));
        }
        if (windows) {
            candidates.add(new AgentCandidate("Windows OpenSSH agent", WindowsSSHAgentConnector::new));
            candidates.add(new AgentCandidate("Pageant", PageantConnector::new));
        }
        return candidates;
    }

    public Optional<AgentConnector> connector() {
        for (AgentCandidate candidate : candidates) {
            Optional<AgentConnector> connector = open(candidate);
            if (connector.isPresent()) {
                return connector;
            }
        }
        return Optional.empty();
    }

    public boolean isAvailable() {
        return connector().isPresent();
    }

    private static Optional<AgentConnector> open(AgentCandidate candidate) {
        try {
            AgentConnector connector = candidate.source().open();
            return connector.isAvailable() ? Optional.of(connector) : Optional.empty();
        } catch (AgentProxyException | RuntimeException | LinkageError e) {
            LOG.debugf("SSH agent %s is not usable: %s", candidate.name(), e.toString());
            return Optional.empty();
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }
}

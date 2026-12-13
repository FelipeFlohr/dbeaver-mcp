package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.AgentConnector;
import com.jcraft.jsch.AgentIdentityRepository;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.KeyPair;
import com.jcraft.jsch.Session;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;

import java.nio.charset.StandardCharsets;

final class SshAuthenticator {

    private static final String PREFERRED_AUTHENTICATIONS = "PreferredAuthentications";

    private final SshAgents agents;

    SshAuthenticator(SshAgents agents) {
        this.agents = agents;
    }

    void addIdentities(JSch jsch, int index, SshHop hop) throws SshTunnelException {
        switch (hop.auth()) {
            case Key key -> addKey(jsch, index, hop, key);
            case Agent agent -> useAgent(jsch, index, hop);
            case Password password -> {
            }
        }
    }

    void configure(Session session, SshHop hop) {
        switch (hop.auth()) {
            case Password password -> {
                String secret = password.password().orElse("");
                session.setPassword(secret);
                session.setUserInfo(new PasswordPrompts(secret));
                session.setConfig(PREFERRED_AUTHENTICATIONS, "password,keyboard-interactive");
            }
            case Key key -> session.setConfig(PREFERRED_AUTHENTICATIONS, "publickey");
            case Agent agent -> session.setConfig(PREFERRED_AUTHENTICATIONS, "publickey");
        }
    }

    private void useAgent(JSch jsch, int index, SshHop hop) throws SshTunnelException {
        AgentConnector connector = agents.connector().orElseThrow(() -> new SshTunnelException(Reason.AUTHENTICATION, index, hop,
                "no SSH agent is running; start ssh-agent (SSH_AUTH_SOCK), the Windows OpenSSH agent or Pageant"));
        jsch.setIdentityRepository(new AgentIdentityRepository(connector));
    }

    private static void addKey(JSch jsch, int index, SshHop hop, Key key) throws SshTunnelException {
        if (key.keyPath() == null) {
            throw new SshTunnelException(Reason.KEY, index, hop, "no private key file is configured");
        }
        byte[] passphrase = key.passphrase().map(value -> value.getBytes(StandardCharsets.UTF_8)).orElse(null);
        try {
            checkPassphrase(jsch, index, hop, key, passphrase);
            jsch.addIdentity(key.keyPath().toString(), passphrase);
        } catch (JSchException e) {
            throw SshFailures.unreadableKey(index, hop, key.keyPath(), e);
        }
    }

    private static void checkPassphrase(JSch jsch, int index, SshHop hop, Key key, byte[] passphrase) throws JSchException, SshTunnelException {
        KeyPair keyPair = KeyPair.load(jsch, key.keyPath().toString());
        try {
            if (keyPair.isEncrypted() && passphrase == null) {
                throw new SshTunnelException(Reason.KEY, index, hop, "the private key " + key.keyPath() + " is protected by a passphrase that is not saved");
            }
            if (keyPair.isEncrypted() && !keyPair.decrypt(passphrase)) {
                throw SshFailures.undecryptableKey(index, hop, key.keyPath());
            }
        } finally {
            keyPair.dispose();
        }
    }
}

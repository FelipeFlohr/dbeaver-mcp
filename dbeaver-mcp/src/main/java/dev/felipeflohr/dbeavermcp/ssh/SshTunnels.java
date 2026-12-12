package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.Channel;
import com.jcraft.jsch.ChannelDirectTCPIP;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.config.McpSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.OutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@ApplicationScoped
public class SshTunnels {

    private static final String LOOPBACK = "127.0.0.1";
    private static final int SERVER_ALIVE_INTERVAL_MILLIS = 30_000;

    private final Duration connectTimeout;
    private final SshAuthenticator authenticator;

    @Inject
    public SshTunnels(McpSettings settings, SshAgents agents) {
        this(Duration.ofSeconds(settings.ssh().connectTimeoutSeconds()), agents);
    }

    public SshTunnels(Duration connectTimeout, SshAgents agents) {
        this.connectTimeout = connectTimeout;
        this.authenticator = new SshAuthenticator(agents);
    }

    public SshTunnel open(SshSettings settings, String targetHost, int targetPort, Deadline deadline) throws SshTunnelException {
        List<SshHop> hops = settings.hops();
        List<Session> sessions = new ArrayList<>();
        try {
            HostAndPort next = new HostAndPort(hops.getFirst().host(), hops.getFirst().port());
            for (int index = 0; index < hops.size(); index++) {
                Session session = connect(index, hops.get(index), next, deadline);
                sessions.add(session);
                boolean last = index == hops.size() - 1;
                HostAndPort destination = last ? new HostAndPort(targetHost, targetPort) : nextHop(hops.get(index + 1));
                next = forward(session, index, hops.get(index), destination, deadline);
            }
            return new ChainedSshTunnel(sessions, next);
        } catch (SshTunnelException e) {
            ChainedSshTunnel.disconnect(sessions);
            throw e;
        }
    }

    private Session connect(int index, SshHop hop, HostAndPort address, Deadline deadline) throws SshTunnelException {
        int timeoutMillis = timeoutMillis(index, hop, deadline);
        JSch jsch = new JSch();
        authenticator.addIdentities(jsch, index, hop);
        try {
            Session session = jsch.getSession(hop.user(), address.host(), address.port());
            session.setConfig("StrictHostKeyChecking", "no");
            session.setHostKeyAlias(hop.host() + ":" + hop.port());
            session.setServerAliveInterval(SERVER_ALIVE_INTERVAL_MILLIS);
            authenticator.configure(session, hop);
            session.connect(timeoutMillis);
            return session;
        } catch (JSchException e) {
            throw SshFailures.connecting(index, hop, e);
        }
    }

    private HostAndPort forward(Session session, int index, SshHop hop, HostAndPort destination, Deadline deadline) throws SshTunnelException {
        probe(session, index, hop, destination, deadline);
        try {
            int localPort = session.setPortForwardingL(LOOPBACK, 0, destination.host(), destination.port());
            return new HostAndPort(LOOPBACK, localPort);
        } catch (JSchException e) {
            throw new SshTunnelException(Reason.NETWORK, index, hop, "cannot listen on a local port: " + e.getMessage());
        }
    }

    private void probe(Session session, int index, SshHop hop, HostAndPort destination, Deadline deadline) throws SshTunnelException {
        int timeoutMillis = timeoutMillis(index, hop, deadline);
        Channel channel = null;
        try {
            channel = session.getStreamForwarder(destination.host(), destination.port());
            ((ChannelDirectTCPIP) channel).setOutputStream(OutputStream.nullOutputStream());
            channel.connect(timeoutMillis);
        } catch (JSchException e) {
            int openFailureCode = channel == null ? SshFailures.NO_OPEN_FAILURE_CODE : channel.getExitStatus();
            throw SshFailures.forwarding(index, hop, destination, openFailureCode, e);
        } finally {
            if (channel != null) {
                channel.disconnect();
            }
        }
    }

    private int timeoutMillis(int index, SshHop hop, Deadline deadline) throws SshTunnelException {
        Duration allowed = deadline.atMost(connectTimeout);
        if (allowed.isZero()) {
            throw new SshTunnelException(Reason.NETWORK, index, hop, "the call reached its " + deadline.describeLimit() + " before the SSH connection was ready");
        }
        return Math.toIntExact(Math.max(1, allowed.toMillis()));
    }

    private static HostAndPort nextHop(SshHop hop) {
        return new HostAndPort(hop.host(), hop.port());
    }
}

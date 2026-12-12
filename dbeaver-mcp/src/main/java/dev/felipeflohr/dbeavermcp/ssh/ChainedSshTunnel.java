package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.Session;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;

import java.util.List;

final class ChainedSshTunnel implements SshTunnel {

    private final List<Session> sessions;
    private final HostAndPort localEndpoint;

    ChainedSshTunnel(List<Session> sessions, HostAndPort localEndpoint) {
        this.sessions = List.copyOf(sessions);
        this.localEndpoint = localEndpoint;
    }

    @Override
    public HostAndPort localEndpoint() {
        return localEndpoint;
    }

    @Override
    public boolean isOpen() {
        return sessions.stream().allMatch(Session::isConnected);
    }

    @Override
    public void close() {
        disconnect(sessions);
    }

    static void disconnect(List<Session> sessions) {
        sessions.reversed().forEach(Session::disconnect);
    }
}

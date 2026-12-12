package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnel;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnels;
import dev.felipeflohr.dbeavermcp.time.Deadline;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class FakeTunnels extends SshTunnels {

    private static final int FIRST_LOCAL_PORT = 41000;

    private final List<FakeTunnel> opened = new CopyOnWriteArrayList<>();
    private final List<Deadline> deadlines = new CopyOnWriteArrayList<>();
    private final AtomicInteger nextPort = new AtomicInteger(FIRST_LOCAL_PORT);
    private volatile SshTunnelException failure;

    public FakeTunnels() {
        super(Duration.ofSeconds(1), FakeAgents.none());
    }

    @Override
    public SshTunnel open(SshSettings settings, String targetHost, int targetPort, Deadline deadline) throws SshTunnelException {
        deadlines.add(deadline);
        if (failure != null) {
            throw failure;
        }
        FakeTunnel tunnel = new FakeTunnel(new HostAndPort("127.0.0.1", nextPort.getAndIncrement()), targetHost + ":" + targetPort);
        opened.add(tunnel);
        return tunnel;
    }

    public void failWith(SshTunnelException exception) {
        failure = exception;
    }

    public List<Deadline> deadlines() {
        return List.copyOf(deadlines);
    }

    public List<FakeTunnel> opened() {
        return List.copyOf(opened);
    }

    public static final class FakeTunnel implements SshTunnel {

        private final HostAndPort localEndpoint;
        private final String target;
        private volatile boolean open = true;

        private FakeTunnel(HostAndPort localEndpoint, String target) {
            this.localEndpoint = localEndpoint;
            this.target = target;
        }

        @Override
        public HostAndPort localEndpoint() {
            return localEndpoint;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void close() {
            open = false;
        }

        public void drop() {
            open = false;
        }

        public String target() {
            return target;
        }
    }
}

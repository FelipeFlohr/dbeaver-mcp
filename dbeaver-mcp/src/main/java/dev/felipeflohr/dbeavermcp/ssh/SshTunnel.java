package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.url.HostAndPort;

public interface SshTunnel extends AutoCloseable {

    HostAndPort localEndpoint();

    boolean isOpen();

    @Override
    void close();
}

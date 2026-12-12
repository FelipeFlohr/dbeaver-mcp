package dev.felipeflohr.dbeavermcp.ssh;

import dev.felipeflohr.dbeavermcp.catalog.SshHop;

public class SshTunnelException extends Exception {

    private final Reason reason;
    private final int hopIndex;
    private final String hopAddress;

    public SshTunnelException(Reason reason, int hopIndex, SshHop hop, String detail) {
        super("SSH hop " + (hopIndex + 1) + " (" + hop.address() + "): " + detail);
        this.reason = reason;
        this.hopIndex = hopIndex;
        this.hopAddress = hop.address();
    }

    public Reason reason() {
        return reason;
    }

    public int hopIndex() {
        return hopIndex;
    }

    public String hopAddress() {
        return hopAddress;
    }

    public enum Reason {
        AUTHENTICATION,
        NETWORK,
        KEY,
        FORWARDING_REFUSED
    }
}

package dev.felipeflohr.dbeavermcp.url;

public record HostAndPort(
        String host,
        int port
) {

    @Override
    public String toString() {
        return host + ":" + port;
    }
}

package dev.felipeflohr.dbeavermcp.url;

@FunctionalInterface
public interface TunnelUrl {

    String through(HostAndPort localEndpoint) throws UnresolvedUrlException;
}

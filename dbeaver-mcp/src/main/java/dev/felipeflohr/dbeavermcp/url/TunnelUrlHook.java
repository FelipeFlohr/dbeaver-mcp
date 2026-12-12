package dev.felipeflohr.dbeavermcp.url;

import java.util.Optional;

@FunctionalInterface
public interface TunnelUrlHook {

    TunnelUrlHook NONE = (originalUrl, localHost, localPort) -> Optional.empty();

    Optional<String> tunnelUrl(String originalUrl, String localHost, int localPort);
}

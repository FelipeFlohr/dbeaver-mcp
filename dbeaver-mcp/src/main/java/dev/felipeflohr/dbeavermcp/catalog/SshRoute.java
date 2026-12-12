package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import dev.felipeflohr.dbeavermcp.url.TunnelUrl;

public record SshRoute(
        SshSettings settings,
        HostAndPort databaseAddress,
        TunnelUrl tunnelUrl
) {}

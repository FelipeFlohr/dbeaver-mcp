package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfigurationSSHTunnelHandler;

public record SshSettings(
        boolean enabled,
        DBeaverConnectionConfigurationSSHTunnelHandler handler
) {}

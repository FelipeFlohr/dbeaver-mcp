package dev.felipeflohr.dbeavermcp.catalog;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Optional;

public record CatalogEntry(
        String project,
        String id,
        String name,
        String provider,
        String driver,
        @Nullable String url,
        @Nullable String host,
        @Nullable String port,
        @Nullable String database,
        @Nullable String server,
        @Nullable String configurationType,
        Map<String, String> properties,
        Map<String, String> providerProperties,
        Optional<Credentials> credentials,
        Optional<SshSettings> ssh
) {

    public CatalogEntry {
        properties = Map.copyOf(properties);
        providerProperties = Map.copyOf(providerProperties);
    }

    public boolean sshEnabled() {
        return ssh.map(SshSettings::enabled).orElse(false);
    }
}

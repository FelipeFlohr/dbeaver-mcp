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
        return ssh.isPresent();
    }

    public CatalogEntry withSsh(SshSettings settings) {
        return new CatalogEntry(
                project,
                id,
                name,
                provider,
                driver,
                url,
                host,
                port,
                database,
                server,
                configurationType,
                properties,
                providerProperties,
                credentials,
                Optional.of(settings)
        );
    }

    public String qualifiedDriverId() {
        return provider + "/" + driver;
    }
}

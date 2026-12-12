package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.Credentials;
import dev.felipeflohr.dbeavermcp.catalog.SshRoute;
import dev.felipeflohr.dbpeek.api.ConnectionSpec;
import dev.felipeflohr.dbpeek.api.Dialect;
import dev.felipeflohr.dbpeek.api.QueryLimits;

import java.sql.Driver;
import java.util.Map;
import java.util.Optional;

record ConnectionTarget(
        String url,
        Credentials credentials,
        Map<String, String> properties,
        Driver driver,
        Dialect dialect,
        Optional<SshRoute> sshRoute
) {

    static ConnectionTarget of(CatalogEntry entry, Available available) {
        return new ConnectionTarget(
                available.url(),
                available.credentials(),
                entry.properties(),
                available.driver().driver(),
                available.dialect().dialect(),
                available.sshRoute()
        );
    }

    ConnectionSpec spec(String connectionUrl) {
        return ConnectionSpec.builder()
                .url(connectionUrl)
                .username(credentials.user())
                .password(credentials.password())
                .queryTimeout(ConnectionSpec.DEFAULT_QUERY_TIMEOUT)
                .maxRows(ConnectionSpec.DEFAULT_MAX_ROWS)
                .properties(properties)
                .build();
    }

    QueryLimits defaultLimits() {
        return spec(url).limits();
    }
}

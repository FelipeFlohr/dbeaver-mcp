package dev.felipeflohr.dbeavermcp.tools;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({
        "connectionName",
        "project",
        "name",
        "provider",
        "driver",
        "url",
        "ssh",
        "available",
        "dialect",
        "driverSource",
        "unavailableReason",
        "detail"
})
public record ConnectionListing(
        String connectionName,
        String project,
        String name,
        String provider,
        String driver,
        String url,
        boolean ssh,
        boolean available,
        String dialect,
        String driverSource,
        String unavailableReason,
        String detail
) {

    public static ConnectionListing of(ResolvedConnection connection) {
        CatalogEntry entry = connection.entry();
        return switch (connection.availability()) {
            case Available available -> new ConnectionListing(
                    connection.displayName(), entry.project(), entry.name(), entry.provider(), entry.driver(), available.url(),
                    entry.sshEnabled(), true, available.dialect().source().name(), available.driver().source().name(), null, null
            );
            case Unavailable unavailable -> new ConnectionListing(
                    connection.displayName(), entry.project(), entry.name(), entry.provider(), entry.driver(), entry.url(),
                    entry.sshEnabled(), false, null, null, unavailable.reason().name(), unavailable.detail()
            );
        };
    }
}

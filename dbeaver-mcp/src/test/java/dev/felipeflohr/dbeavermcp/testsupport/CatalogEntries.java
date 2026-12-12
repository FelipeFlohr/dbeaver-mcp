package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.Credentials;

import java.util.Map;
import java.util.Optional;

public final class CatalogEntries {

    private CatalogEntries() {
    }

    public static CatalogEntry entry(String project, String name) {
        return entry(project, name, "postgresql", "postgres-jdbc");
    }

    public static CatalogEntry entry(String project, String name, String provider, String driver) {
        return new CatalogEntry(
                project,
                project + "-" + name,
                name,
                provider,
                driver,
                null,
                "localhost",
                "5432",
                "app",
                null,
                "MANUAL",
                Map.of(),
                Map.of(),
                Optional.of(new Credentials("reader", "pw")),
                Optional.empty()
        );
    }
}

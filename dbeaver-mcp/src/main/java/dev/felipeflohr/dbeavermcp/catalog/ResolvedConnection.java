package dev.felipeflohr.dbeavermcp.catalog;

public record ResolvedConnection(
        CatalogEntry entry,
        String displayName,
        Availability availability
) {}

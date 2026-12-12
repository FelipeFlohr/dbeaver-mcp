package dev.felipeflohr.dbeavermcp.catalog;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public final class ConnectionNames {

    private static final String PROJECT_SEPARATOR = "/";

    private ConnectionNames() {
    }

    public static Map<CatalogEntry, String> displayNames(List<CatalogEntry> entries) {
        Map<CatalogEntry, String> names = new LinkedHashMap<>();
        for (CatalogEntry entry : entries) {
            names.put(entry, isUniqueName(entry.name(), entries) ? entry.name() : qualifiedName(entry));
        }
        return names;
    }

    public static CatalogEntry resolve(String requested, List<CatalogEntry> entries) throws UnknownConnectionException {
        List<CatalogEntry> byName = matching(entries, entry -> entry.name().equals(requested));
        if (byName.size() == 1) {
            return byName.getFirst();
        }
        List<CatalogEntry> byQualifiedName = matching(entries, entry -> qualifiedName(entry).equals(requested));
        if (byQualifiedName.size() == 1) {
            return byQualifiedName.getFirst();
        }
        if (byName.size() > 1 || byQualifiedName.size() > 1) {
            throw ambiguous(requested, byName.isEmpty() ? byQualifiedName : byName);
        }
        throw notFound(requested, entries);
    }

    private static boolean isUniqueName(String name, List<CatalogEntry> entries) {
        return matching(entries, entry -> entry.name().equals(name)).size() == 1;
    }

    private static String qualifiedName(CatalogEntry entry) {
        return entry.project() + PROJECT_SEPARATOR + entry.name();
    }

    private static List<CatalogEntry> matching(List<CatalogEntry> entries, Predicate<CatalogEntry> condition) {
        return entries.stream().filter(condition).toList();
    }

    private static UnknownConnectionException ambiguous(String requested, List<CatalogEntry> candidates) {
        return new UnknownConnectionException("Connection name '" + requested + "' is ambiguous; use one of: "
                + String.join(", ", candidates.stream().map(ConnectionNames::qualifiedName).toList()));
    }

    private static UnknownConnectionException notFound(String requested, List<CatalogEntry> entries) {
        if (entries.isEmpty()) {
            return new UnknownConnectionException("Connection '" + requested + "' not found: there are no connections in DBeaver");
        }
        Collection<String> available = displayNames(entries).values();
        return new UnknownConnectionException("Connection '" + requested + "' not found; available connections: "
                + String.join(", ", available));
    }
}

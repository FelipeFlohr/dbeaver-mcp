package dev.felipeflohr.dbeavermcp.catalog;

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
            names.put(entry, displayName(entry, entries));
        }
        return names;
    }

    public static CatalogEntry resolve(String requested, List<CatalogEntry> entries) throws UnknownConnectionException {
        Map<CatalogEntry, String> displayNames = displayNames(entries);
        List<CatalogEntry> byDisplayName = matching(entries, entry -> displayNames.get(entry).equals(requested));
        if (byDisplayName.size() == 1) {
            return byDisplayName.getFirst();
        }
        List<CatalogEntry> byQualifiedName = matching(entries, entry -> qualifiedName(entry).equals(requested));
        List<CatalogEntry> candidates = byQualifiedName.isEmpty()
                ? matching(entries, entry -> entry.name().equals(requested))
                : byQualifiedName;
        if (candidates.size() == 1) {
            return candidates.getFirst();
        }
        if (candidates.size() > 1) {
            throw ambiguous(requested, candidates, displayNames);
        }
        throw notFound(requested, displayNames);
    }

    private static String displayName(CatalogEntry entry, List<CatalogEntry> entries) {
        if (isUniqueName(entry, entries)) {
            return entry.name();
        }
        if (isUniqueQualifiedName(entry, entries)) {
            return qualifiedName(entry);
        }
        return qualifiedName(entry) + " [" + entry.id() + "]";
    }

    private static boolean isUniqueName(CatalogEntry entry, List<CatalogEntry> entries) {
        return entries.stream().noneMatch(other -> other != entry
                && (other.name().equals(entry.name()) || qualifiedName(other).equals(entry.name())));
    }

    private static boolean isUniqueQualifiedName(CatalogEntry entry, List<CatalogEntry> entries) {
        return entries.stream().noneMatch(other -> other != entry && qualifiedName(other).equals(qualifiedName(entry)));
    }

    private static String qualifiedName(CatalogEntry entry) {
        return entry.project() + PROJECT_SEPARATOR + entry.name();
    }

    private static List<CatalogEntry> matching(List<CatalogEntry> entries, Predicate<CatalogEntry> condition) {
        return entries.stream().filter(condition).toList();
    }

    private static UnknownConnectionException ambiguous(
            String requested,
            List<CatalogEntry> candidates,
            Map<CatalogEntry, String> displayNames
    ) {
        return new UnknownConnectionException("Connection name '" + requested + "' is ambiguous; use one of: "
                + String.join(", ", candidates.stream().map(displayNames::get).toList()));
    }

    private static UnknownConnectionException notFound(String requested, Map<CatalogEntry, String> displayNames) {
        if (displayNames.isEmpty()) {
            return new UnknownConnectionException("Connection '" + requested + "' not found: there are no connections in DBeaver");
        }
        return new UnknownConnectionException("Connection '" + requested + "' not found; available connections: "
                + String.join(", ", displayNames.values()));
    }
}

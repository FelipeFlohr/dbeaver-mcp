package dev.felipeflohr.dbeavermcp.url;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverDefinition;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases.Official;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class ConnectionUrls {

    private static final String ORACLE_THIN = "oracle/oracle_thin";
    private static final String ORACLE_SID_OR_SERVICE = "@dbeaver-sid-service@";
    private static final String ORACLE_SID = "SID";

    public String resolve(CatalogEntry entry, DBeaverDrivers drivers) throws UnresolvedUrlException {
        if (!isBlank(entry.url())) {
            return entry.url();
        }
        Optional<Official> official = OfficialDatabases.find(entry.provider(), entry.driver());
        Optional<DBeaverDriverDefinition> definition = drivers.findProvider(entry.provider())
                .flatMap(provider -> provider.findDriver(entry.driver()));
        String defaultPort = firstPresent(definition.map(DBeaverDriverDefinition::getPort), official.map(Official::defaultPort));
        if (ORACLE_THIN.equals(qualifiedId(entry))) {
            return oracleUrl(entry, defaultPort);
        }
        String template = firstPresent(definition.map(DBeaverDriverDefinition::getSampleUrl), official.map(Official::urlTemplate));
        if (template == null) {
            throw new UnresolvedUrlException("Connection " + entry.name() + " has no URL and DBeaver has no URL template for " + qualifiedId(entry));
        }
        return expand(entry, template, defaultPort);
    }

    private static String expand(CatalogEntry entry, String template, String defaultPort) throws UnresolvedUrlException {
        try {
            return JdbcUrlTemplate.expand(template, variables(entry, defaultPort));
        } catch (IllegalArgumentException e) {
            throw new UnresolvedUrlException("Cannot build the URL of connection " + entry.name() + ": " + e.getMessage());
        }
    }

    private static Map<String, String> variables(CatalogEntry entry, String defaultPort) {
        Map<String, String> variables = new HashMap<>();
        putIfPresent(variables, "host", entry.host());
        putIfPresent(variables, "port", portOrDefault(entry, defaultPort));
        putIfPresent(variables, "database", entry.database());
        putIfPresent(variables, "file", entry.database());
        putIfPresent(variables, "folder", entry.database());
        putIfPresent(variables, "server", entry.server());
        return variables;
    }

    private static String oracleUrl(CatalogEntry entry, String defaultPort) {
        String address = entry.host() + ":" + portOrDefault(entry, defaultPort);
        if (ORACLE_SID.equalsIgnoreCase(entry.providerProperties().get(ORACLE_SID_OR_SERVICE))) {
            return "jdbc:oracle:thin:@" + address + ":" + entry.database();
        }
        return "jdbc:oracle:thin:@//" + address + "/" + entry.database();
    }

    private static String portOrDefault(CatalogEntry entry, String defaultPort) {
        return isBlank(entry.port()) ? defaultPort : entry.port();
    }

    private static String firstPresent(Optional<String> preferred, Optional<String> fallback) {
        return preferred.filter(value -> !isBlank(value)).or(() -> fallback).orElse(null);
    }

    private static String qualifiedId(CatalogEntry entry) {
        return entry.provider() + "/" + entry.driver();
    }

    private static void putIfPresent(Map<String, String> variables, String name, String value) {
        if (!isBlank(value)) {
            variables.put(name, value);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

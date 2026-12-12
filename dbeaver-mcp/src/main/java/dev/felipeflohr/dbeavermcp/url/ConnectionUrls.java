package dev.felipeflohr.dbeavermcp.url;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverDefinition;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class ConnectionUrls {

    private static final String ORACLE_THIN = "oracle/oracle_thin";
    private static final String ORACLE_SID_OR_SERVICE = "@dbeaver-sid-service@";
    private static final String ORACLE_SID = "SID";
    private static final String ORACLE_DEFAULT_PORT = "1521";

    public String resolve(CatalogEntry entry, DBeaverDrivers drivers) throws UnresolvedUrlException {
        if (!isBlank(entry.url())) {
            return entry.url();
        }
        if (ORACLE_THIN.equals(entry.provider() + "/" + entry.driver())) {
            return oracleUrl(entry);
        }
        Optional<DBeaverDriverDefinition> definition = drivers.findProvider(entry.provider())
                .flatMap(provider -> provider.findDriver(entry.driver()));
        String template = definition.map(DBeaverDriverDefinition::getSampleUrl)
                .filter(sample -> !isBlank(sample))
                .orElseThrow(() -> new UnresolvedUrlException("Connection " + entry.name() + " has no URL and DBeaver has no URL template for "
                        + entry.provider() + "/" + entry.driver()));
        return expand(entry, template, definition.map(DBeaverDriverDefinition::getPort).orElse(null));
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
        putIfPresent(variables, "port", isBlank(entry.port()) ? defaultPort : entry.port());
        putIfPresent(variables, "database", entry.database());
        putIfPresent(variables, "file", entry.database());
        putIfPresent(variables, "folder", entry.database());
        putIfPresent(variables, "server", entry.server());
        return variables;
    }

    private static String oracleUrl(CatalogEntry entry) {
        String port = isBlank(entry.port()) ? ORACLE_DEFAULT_PORT : entry.port();
        if (ORACLE_SID.equalsIgnoreCase(entry.providerProperties().get(ORACLE_SID_OR_SERVICE))) {
            return "jdbc:oracle:thin:@" + entry.host() + ":" + port + ":" + entry.database();
        }
        return "jdbc:oracle:thin:@//" + entry.host() + ":" + port + "/" + entry.database();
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

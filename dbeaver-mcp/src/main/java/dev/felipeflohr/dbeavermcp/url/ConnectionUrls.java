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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@ApplicationScoped
public class ConnectionUrls {

    private static final String ORACLE_THIN = "oracle/oracle_thin";
    private static final String ORACLE_SID_OR_SERVICE = "@dbeaver-sid-service@";
    private static final String ORACLE_SID = "SID";
    private static final String ADDRESS_START = "(?<=[/@(=])";
    private static final String HOST_AND_PORT_END = "(?=[:/?;)]|$)";
    private static final String HOST_END = "(?=[/?;]|$)";

    public String resolve(CatalogEntry entry, DBeaverDrivers drivers) throws UnresolvedUrlException {
        return resolve(entry, drivers, Optional.empty(), TunnelUrlHook.NONE);
    }

    public String resolve(CatalogEntry entry, DBeaverDrivers drivers, Optional<HostAndPort> tunnelEndpoint, TunnelUrlHook hook)
            throws UnresolvedUrlException {
        DriverDefaults defaults = DriverDefaults.of(entry, drivers);
        if (tunnelEndpoint.isEmpty()) {
            return isBlank(entry.url()) ? build(entry, defaults, entry.host(), portOrDefault(entry, defaults)) : entry.url();
        }
        HostAndPort local = tunnelEndpoint.get();
        if (isBlank(entry.url())) {
            return build(entry, defaults, local.host(), String.valueOf(local.port()));
        }
        Optional<String> replaced = replaceAddress(entry, defaults, local).or(() -> hook.tunnelUrl(entry.url(), local.host(), local.port()));
        return replaced.orElseThrow(() -> new UnresolvedUrlException("Cannot route the stored URL of connection " + entry.name()
                + " through the SSH tunnel: it does not contain the host " + entry.host()
                + "; override tunnelUrl in the database's dialect.groovy"));
    }

    public HostAndPort databaseAddress(CatalogEntry entry, DBeaverDrivers drivers) throws UnresolvedUrlException {
        String port = portOrDefault(entry, DriverDefaults.of(entry, drivers));
        if (isBlank(entry.host()) || isBlank(port)) {
            throw new UnresolvedUrlException("Connection " + entry.name() + " has no host and port for the SSH tunnel to reach");
        }
        try {
            return new HostAndPort(entry.host(), Integer.parseInt(port.trim()));
        } catch (NumberFormatException e) {
            throw new UnresolvedUrlException("Connection " + entry.name() + " has an invalid port: " + port);
        }
    }

    private static Optional<String> replaceAddress(CatalogEntry entry, DriverDefaults defaults, HostAndPort local) {
        if (isBlank(entry.host())) {
            return Optional.empty();
        }
        String port = portOrDefault(entry, defaults);
        Optional<String> withPort = isBlank(port) ? Optional.empty() : replaceAddress(entry.url(), entry.host() + ":" + port, HOST_AND_PORT_END, local);
        return withPort.or(() -> replaceAddress(entry.url(), entry.host(), HOST_END, local));
    }

    private static Optional<String> replaceAddress(String url, String address, String end, HostAndPort local) {
        Matcher matcher = Pattern.compile(ADDRESS_START + Pattern.quote(address) + end).matcher(url);
        if (!matcher.find()) {
            return Optional.empty();
        }
        return Optional.of(url.substring(0, matcher.start()) + local + url.substring(matcher.end()));
    }

    private static String build(CatalogEntry entry, DriverDefaults defaults, String host, String port) throws UnresolvedUrlException {
        if (ORACLE_THIN.equals(qualifiedId(entry))) {
            return oracleUrl(entry, host, port);
        }
        if (defaults.template() == null) {
            throw new UnresolvedUrlException("Connection " + entry.name() + " has no URL and DBeaver has no URL template for " + qualifiedId(entry));
        }
        try {
            return JdbcUrlTemplate.expand(defaults.template(), variables(entry, host, port));
        } catch (IllegalArgumentException e) {
            throw new UnresolvedUrlException("Cannot build the URL of connection " + entry.name() + ": " + e.getMessage());
        }
    }

    private static Map<String, String> variables(CatalogEntry entry, String host, String port) {
        Map<String, String> variables = new HashMap<>();
        putIfPresent(variables, "host", host);
        putIfPresent(variables, "port", port);
        putIfPresent(variables, "database", entry.database());
        putIfPresent(variables, "file", entry.database());
        putIfPresent(variables, "folder", entry.database());
        putIfPresent(variables, "server", entry.server());
        return variables;
    }

    private static String oracleUrl(CatalogEntry entry, String host, String port) {
        String address = host + ":" + port;
        if (ORACLE_SID.equalsIgnoreCase(entry.providerProperties().get(ORACLE_SID_OR_SERVICE))) {
            return "jdbc:oracle:thin:@" + address + ":" + entry.database();
        }
        return "jdbc:oracle:thin:@//" + address + "/" + entry.database();
    }

    private static String portOrDefault(CatalogEntry entry, DriverDefaults defaults) {
        return isBlank(entry.port()) ? defaults.port() : entry.port();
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

    private record DriverDefaults(
            String template,
            String port
    ) {

        static DriverDefaults of(CatalogEntry entry, DBeaverDrivers drivers) {
            Optional<Official> official = OfficialDatabases.find(entry.provider(), entry.driver());
            Optional<DBeaverDriverDefinition> definition = drivers.findProvider(entry.provider())
                    .flatMap(provider -> provider.findDriver(entry.driver()));
            return new DriverDefaults(
                    firstPresent(definition.map(DBeaverDriverDefinition::getSampleUrl), official.map(Official::urlTemplate)),
                    firstPresent(definition.map(DBeaverDriverDefinition::getPort), official.map(Official::defaultPort))
            );
        }

        private static String firstPresent(Optional<String> preferred, Optional<String> fallback) {
            return preferred.filter(value -> !isBlank(value)).or(() -> fallback).orElse(null);
        }
    }
}

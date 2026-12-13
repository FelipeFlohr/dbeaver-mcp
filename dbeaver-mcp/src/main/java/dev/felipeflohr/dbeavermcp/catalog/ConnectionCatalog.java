package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolders;
import dev.felipeflohr.dbeavermcp.dialect.DialectResolver;
import dev.felipeflohr.dbeavermcp.dialect.NoDialectException;
import dev.felipeflohr.dbeavermcp.dialect.ResolvedDialect;
import dev.felipeflohr.dbeavermcp.dialect.ScriptCompilationException;
import dev.felipeflohr.dbeavermcp.driver.DriverCatalog;
import dev.felipeflohr.dbeavermcp.driver.DriverNotFoundException;
import dev.felipeflohr.dbeavermcp.driver.DriverResolver;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;
import dev.felipeflohr.dbeavermcp.ssh.SshAgents;
import dev.felipeflohr.dbeavermcp.url.ConnectionUrls;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import dev.felipeflohr.dbeavermcp.url.TunnelUrl;
import dev.felipeflohr.dbeavermcp.url.UnresolvedUrlException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class ConnectionCatalog {

    private static final String CREDENTIALS_NOT_SAVED = "the password is not saved in DBeaver; enable Save password in the connection settings";
    private static final String UNEXPECTED_ERROR = "unexpected failure while resolving the connection: ";
    private static final HostAndPort TUNNEL_PROBE = new HostAndPort("127.0.0.1", 0);

    private final DbeaverReader reader;
    private final DatabaseFolders folders;
    private final DriverCatalog driverCatalog;
    private final DriverResolver driverResolver;
    private final DialectResolver dialectResolver;
    private final ConnectionUrls urls;
    private final SshAgents agents;

    @Inject
    public ConnectionCatalog(
            DbeaverReader reader,
            DatabaseFolders folders,
            DriverCatalog driverCatalog,
            DriverResolver driverResolver,
            DialectResolver dialectResolver,
            ConnectionUrls urls,
            SshAgents agents
    ) {
        this.reader = reader;
        this.folders = folders;
        this.driverCatalog = driverCatalog;
        this.driverResolver = driverResolver;
        this.dialectResolver = dialectResolver;
        this.urls = urls;
        this.agents = agents;
    }

    public List<ResolvedConnection> list() {
        List<CatalogEntry> entries = reader.read();
        Map<CatalogEntry, String> displayNames = ConnectionNames.displayNames(entries);
        DBeaverDrivers drivers = driverCatalog.drivers();
        return entries.stream()
                .map(entry -> new ResolvedConnection(entry, displayNames.get(entry), availability(entry, drivers)))
                .toList();
    }

    public ResolvedConnection get(String requestedName) throws UnknownConnectionException {
        List<CatalogEntry> entries = reader.read();
        CatalogEntry entry = ConnectionNames.resolve(requestedName, entries);
        String displayName = ConnectionNames.displayNames(entries).get(entry);
        return new ResolvedConnection(entry, displayName, availability(entry, driverCatalog.drivers()));
    }

    private SshRoute sshRoute(CatalogEntry entry, DBeaverDrivers drivers, ResolvedDialect dialect) throws UnresolvedUrlException {
        HostAndPort databaseAddress = urls.databaseAddress(entry, drivers);
        TunnelUrl tunnelUrl = local -> urls.resolve(entry, drivers, Optional.of(local), dialect.tunnelUrlHook());
        tunnelUrl.through(TUNNEL_PROBE);
        return new SshRoute(entry.ssh().orElseThrow(), databaseAddress, tunnelUrl);
    }

    private Availability availability(CatalogEntry entry, DBeaverDrivers drivers) {
        Optional<Unavailable> sshProblem = entry.ssh().flatMap(settings -> SshReadiness.check(settings, agents));
        if (sshProblem.isPresent()) {
            return sshProblem.get();
        }
        Optional<Credentials> credentials = entry.credentials();
        if (credentials.isEmpty()) {
            return new Unavailable(UnavailableReason.CREDENTIALS_NOT_SAVED, CREDENTIALS_NOT_SAVED);
        }
        try {
            Optional<DatabaseFolder> folder = folders.find(entry.provider(), entry.driver());
            ResolvedDriver driver = driverResolver.resolve(entry, folder);
            ResolvedDialect dialect = dialectResolver.resolve(entry, folder, driver);
            String url = urls.resolve(entry, drivers);
            Optional<SshRoute> route = entry.sshEnabled() ? Optional.of(sshRoute(entry, drivers, dialect)) : Optional.empty();
            return new Available(driver, dialect, url, credentials.get(), route);
        } catch (DriverNotFoundException e) {
            return new Unavailable(UnavailableReason.DRIVER_NOT_FOUND, e.getMessage());
        } catch (NoDialectException e) {
            return new Unavailable(UnavailableReason.NO_DIALECT, e.getMessage());
        } catch (ScriptCompilationException e) {
            return new Unavailable(UnavailableReason.SCRIPT_ERROR, e.getMessage());
        } catch (UnresolvedUrlException e) {
            return new Unavailable(UnavailableReason.URL_UNRESOLVED, e.getMessage());
        } catch (RuntimeException e) {
            return new Unavailable(UnavailableReason.UNEXPECTED_ERROR, UNEXPECTED_ERROR + e);
        }
    }
}

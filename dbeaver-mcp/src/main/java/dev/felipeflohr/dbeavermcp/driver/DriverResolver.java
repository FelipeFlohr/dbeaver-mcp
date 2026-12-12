package dev.felipeflohr.dbeavermcp.driver;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverDefinition;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverFile;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverLibrary;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases.Official;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Driver;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class DriverResolver implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(DriverResolver.class);
    private static final String LOADER_NAME_PREFIX = "driver:";

    private final DriverCatalog catalog;
    private final Map<List<Path>, ChildFirstClassLoader> loadersByJars = new ConcurrentHashMap<>();

    @Inject
    public DriverResolver(DriverCatalog catalog) {
        this.catalog = catalog;
    }

    public ResolvedDriver resolve(CatalogEntry entry, Optional<DatabaseFolder> folder) throws DriverNotFoundException {
        Optional<Official> official = OfficialDatabases.find(entry.provider(), entry.driver());
        Optional<DatabaseFolder> override = folder.filter(candidate -> !candidate.jars().isEmpty());
        if (override.isPresent()) {
            return fromOverride(entry, override.get(), official);
        }
        if (official.isPresent()) {
            return fromApplication(official.get());
        }
        return fromDbeaver(entry);
    }

    @PreDestroy
    @Override
    public void close() {
        loadersByJars.values().forEach(DriverResolver::closeQuietly);
        loadersByJars.clear();
    }

    private ResolvedDriver fromOverride(CatalogEntry entry, DatabaseFolder folder, Optional<Official> official)
            throws DriverNotFoundException {
        if (official.isPresent()) {
            LOG.warnf("Using the JDBC driver from %s instead of the embedded %s driver: untested combination",
                    folder.path(), official.get().name());
        }
        return fromJars(entry, overrideClassName(entry, folder, official), folder.jars(), DriverSource.OVERRIDE);
    }

    private String overrideClassName(CatalogEntry entry, DatabaseFolder folder, Optional<Official> official)
            throws DriverNotFoundException {
        Optional<String> className = official.isPresent()
                ? official.map(Official::driverClassName)
                : dbeaverDefinition(entry).map(DBeaverDriverDefinition::getDriverClassName);
        return className.orElseThrow(() -> new DriverNotFoundException("The JDBC driver class for " + qualifiedId(entry)
                + " is unknown: DBeaver has no driver class for it, so the JAR files in " + folder.path() + " cannot be used"));
    }

    private ResolvedDriver fromApplication(Official official) throws DriverNotFoundException {
        ClassLoader applicationLoader = DriverResolver.class.getClassLoader();
        String className = official.driverClassName();
        return new ResolvedDriver(instantiate(className, applicationLoader), className, applicationLoader, DriverSource.EMBEDDED, List.of());
    }

    private ResolvedDriver fromDbeaver(CatalogEntry entry) throws DriverNotFoundException {
        DBeaverDriverDefinition definition = dbeaverDefinition(entry)
                .orElseThrow(() -> notFound(entry, "DBeaver has no downloaded files for it"));
        List<DBeaverDriverFile> files = jarFiles(definition);
        if (files.isEmpty()) {
            throw notFound(entry, "DBeaver has no downloaded files for it");
        }
        List<String> missing = missingFiles(files);
        if (!missing.isEmpty()) {
            throw notFound(entry, "these driver files are missing: " + String.join(", ", missing));
        }
        String className = definition.getDriverClassName();
        if (className == null) {
            throw notFound(entry, "DBeaver has no driver class for it");
        }
        return fromJars(entry, className, files.stream().map(DBeaverDriverFile::getPath).toList(), DriverSource.DBEAVER);
    }

    private ResolvedDriver fromJars(CatalogEntry entry, String className, List<Path> jars, DriverSource source)
            throws DriverNotFoundException {
        List<Path> sortedJars = jars.stream().map(jar -> jar.toAbsolutePath().normalize()).sorted().toList();
        ClassLoader loader = loadersByJars.computeIfAbsent(sortedJars, key -> newLoader(entry, key));
        return new ResolvedDriver(instantiate(className, loader), className, loader, source, jars);
    }

    private Optional<DBeaverDriverDefinition> dbeaverDefinition(CatalogEntry entry) {
        return catalog.drivers()
                .findProvider(entry.provider())
                .flatMap(provider -> provider.findDriver(entry.driver()));
    }

    private static ChildFirstClassLoader newLoader(CatalogEntry entry, List<Path> jars) {
        return new ChildFirstClassLoader(LOADER_NAME_PREFIX + qualifiedId(entry), jars, DriverResolver.class.getClassLoader());
    }

    private static List<String> missingFiles(List<DBeaverDriverFile> files) {
        return files.stream()
                .filter(file -> file.getPath() == null || !Files.isRegularFile(file.getPath()))
                .map(DBeaverDriverFile::getRawPath)
                .toList();
    }

    private static List<DBeaverDriverFile> jarFiles(DBeaverDriverDefinition definition) {
        return definition.getLibraries().stream()
                .filter(DBeaverDriverLibrary::isJar)
                .flatMap(library -> library.getFiles().stream())
                .toList();
    }

    private static Driver instantiate(String className, ClassLoader loader) throws DriverNotFoundException {
        try {
            return Class.forName(className, true, loader).asSubclass(Driver.class).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            throw new DriverNotFoundException("Cannot load the JDBC driver class " + className + ": " + e, e);
        }
    }

    private static void closeQuietly(ChildFirstClassLoader loader) {
        try {
            loader.close();
        } catch (IOException e) {
            LOG.debugf("Cannot close the driver class loader %s: %s", loader.getName(), e.getMessage());
        }
    }

    private static DriverNotFoundException notFound(CatalogEntry entry, String reason) {
        return new DriverNotFoundException("No JDBC driver found for " + qualifiedId(entry) + " (" + reason + "). "
                + "Either open the connection once in DBeaver so it downloads the driver, "
                + "or put the driver JAR files in databases/" + qualifiedId(entry) + "/ inside the dbeaver-mcp installation.");
    }

    private static String qualifiedId(CatalogEntry entry) {
        return entry.provider() + "/" + entry.driver();
    }
}

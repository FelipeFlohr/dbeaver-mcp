package dev.felipeflohr.dbeavermcp.database;

import dev.felipeflohr.dbeavermcp.config.McpSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@ApplicationScoped
public class DatabaseFolders {

    private static final Logger LOG = Logger.getLogger(DatabaseFolders.class);
    private static final String DATABASES = "databases";
    private static final String GENERIC_PROVIDER = "generic";
    private static final String SCRIPT = "dialect.groovy";
    private static final String JAR_EXTENSION = ".jar";

    private final Optional<Path> databasesRoot;

    @Inject
    public DatabaseFolders(McpSettings settings) {
        this(settings.installDir());
    }

    public DatabaseFolders(Optional<Path> installDir) {
        this.databasesRoot = installDir.map(dir -> dir.resolve(DATABASES));
        databasesRoot.ifPresent(DatabaseFolders::warnAboutGenericProviderFolder);
    }

    public Optional<DatabaseFolder> find(String provider, String driver) {
        return databasesRoot.flatMap(root -> {
            Path providerFolder = root.resolve(provider);
            Optional<DatabaseFolder> driverFolder = load(providerFolder.resolve(driver));
            if (driverFolder.isPresent() || GENERIC_PROVIDER.equals(provider)) {
                return driverFolder;
            }
            return load(providerFolder);
        });
    }

    private static Optional<DatabaseFolder> load(Path folder) {
        if (!Files.isDirectory(folder)) {
            return Optional.empty();
        }
        Path script = folder.resolve(SCRIPT);
        return Optional.of(new DatabaseFolder(
                folder,
                Files.isRegularFile(script) ? Optional.of(script) : Optional.empty(),
                jarsIn(folder)
        ));
    }

    private static List<Path> jarsIn(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().endsWith(JAR_EXTENSION))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void warnAboutGenericProviderFolder(Path root) {
        load(root.resolve(GENERIC_PROVIDER))
                .filter(folder -> folder.script().isPresent() || !folder.jars().isEmpty())
                .ifPresent(folder -> LOG.warnf(
                        "%s is ignored: generic connections only use databases/generic/<driver>/ folders", folder.path()));
    }
}

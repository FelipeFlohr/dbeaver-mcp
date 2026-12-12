package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeaverconfig.DBeaverCipher;
import dev.felipeflohr.dbeaverconfig.DBeaverCipherImpl;
import dev.felipeflohr.dbeaverconfig.DBeaverDataSource;
import dev.felipeflohr.dbeaverconfig.DBeaverDataSourceImpl;
import dev.felipeflohr.dbeaverconfig.DBeaverWorkspace;
import dev.felipeflohr.dbeaverconfig.DBeaverWorkspaceImpl;
import dev.felipeflohr.dbeaverconfig.data.auth.DBeaverAuthConnection;
import dev.felipeflohr.dbeaverconfig.data.auth.DBeaverAuthConnectionData;
import dev.felipeflohr.dbeaverconfig.data.config.DBeaverCipherConfig;
import dev.felipeflohr.dbeaverconfig.data.config.DBeaverDataSourceConfig;
import dev.felipeflohr.dbeaverconfig.data.config.DBeaverWorkspaceConfig;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnection;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfiguration;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfigurationHandlers;
import dev.felipeflohr.dbeaverconfig.data.workspace.DBeaverProject;
import dev.felipeflohr.dbeaverconfig.exception.DBeaverConfigException;
import dev.felipeflohr.dbeaverconfig.exception.DBeaverDataDirectoryUnavailableException;
import dev.felipeflohr.dbeavermcp.config.McpSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@ApplicationScoped
public class DbeaverReader {

    private static final Logger LOG = Logger.getLogger(DbeaverReader.class);

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private final DBeaverWorkspace workspace = new DBeaverWorkspaceImpl();
    private final DBeaverDataSource dataSource = new DBeaverDataSourceImpl(JSON);
    private final DBeaverCipher cipher = new DBeaverCipherImpl(JSON);

    private final Optional<Path> workspaceDir;

    @Inject
    public DbeaverReader(McpSettings settings) {
        this(settings.dbeaver().workspaceDir());
    }

    public DbeaverReader(Optional<Path> workspaceDir) {
        this.workspaceDir = workspaceDir;
    }

    public List<CatalogEntry> read() {
        try {
            return read(workspaceDir.orElseGet(() -> DBeaverWorkspaceConfig.ofDefault().getWorkspacePath()));
        } catch (DBeaverDataDirectoryUnavailableException e) {
            LOG.warnf("Cannot locate the DBeaver workspace: %s", e.getMessage());
            return List.of();
        }
    }

    private List<CatalogEntry> read(Path workspacePath) {
        List<DBeaverProject> projects;
        try {
            projects = workspace.getProjects(new DBeaverWorkspaceConfig(workspacePath));
        } catch (DBeaverConfigException e) {
            LOG.warnf("Cannot read the DBeaver workspace %s: %s", workspacePath, e.getMessage());
            return List.of();
        }
        List<CatalogEntry> entries = new ArrayList<>();
        for (DBeaverProject project : projects) {
            entries.addAll(readSafely(project));
        }
        return List.copyOf(entries);
    }

    private List<CatalogEntry> readSafely(DBeaverProject project) {
        try {
            return readProject(project);
        } catch (DBeaverConfigException | RuntimeException e) {
            LOG.warnf("Skipping DBeaver project %s: %s", project.name(), e.getMessage());
            return List.of();
        }
    }

    private List<CatalogEntry> readProject(DBeaverProject project) throws DBeaverConfigException {
        Map<String, DBeaverAuthConnectionData> secrets = readSecrets(project);
        List<CatalogEntry> entries = new ArrayList<>();
        for (Path file : project.dataSourcesFiles()) {
            Map<String, DBeaverConnection> connections = dataSource.getDataSources(new DBeaverDataSourceConfig(file)).getConnections();
            if (connections != null) {
                connections.forEach((id, connection) -> entries.add(toEntry(project.name(), id, connection, secrets.get(id))));
            }
        }
        return entries;
    }

    private Map<String, DBeaverAuthConnectionData> readSecrets(DBeaverProject project) throws DBeaverConfigException {
        Path credentialsFile = project.credentialsFile();
        if (credentialsFile == null) {
            return Map.of();
        }
        DBeaverCipherConfig config = new DBeaverCipherConfig(DBeaverCipherConfig.DEFAULT_KEY, DBeaverCipherConfig.DEFAULT_IV_KEY, credentialsFile);
        return cipher.getConnectionsAuthentication(config);
    }

    private static CatalogEntry toEntry(String project, String id, DBeaverConnection connection, @Nullable DBeaverAuthConnectionData secret) {
        DBeaverConnectionConfiguration configuration = Objects.requireNonNullElseGet(connection.getConfiguration(), DBeaverConnectionConfiguration::new);
        return new CatalogEntry(
                project,
                id,
                Objects.requireNonNullElse(connection.getName(), id),
                connection.getProvider(),
                connection.getDriver(),
                configuration.getUrl(),
                configuration.getHost(),
                configuration.getPort(),
                configuration.getDatabase(),
                configuration.getServer(),
                configuration.getConfigurationType(),
                withoutNullValues(configuration.getProperties()),
                withoutNullValues(configuration.getProviderProperties()),
                credentials(connection, secret),
                ssh(configuration.getHandlers())
        );
    }

    private static Optional<Credentials> credentials(DBeaverConnection connection, @Nullable DBeaverAuthConnectionData secret) {
        if (!connection.isSavePassword()) {
            return Optional.empty();
        }
        DBeaverAuthConnection stored = secret == null ? null : secret.getConnection();
        if (stored == null) {
            return Optional.of(Credentials.empty());
        }
        return Optional.of(new Credentials(
                Objects.requireNonNullElse(stored.getUser(), ""),
                Objects.requireNonNullElse(stored.getPassword(), "")
        ));
    }

    private static Optional<SshSettings> ssh(@Nullable DBeaverConnectionConfigurationHandlers handlers) {
        return Optional.ofNullable(handlers)
                .map(DBeaverConnectionConfigurationHandlers::getSshTunnel)
                .map(tunnel -> new SshSettings(tunnel.isEnabled(), tunnel));
    }

    private static Map<String, String> withoutNullValues(@Nullable Map<String, String> values) {
        Map<String, String> copy = new LinkedHashMap<>();
        if (values != null) {
            values.forEach((key, value) -> {
                if (key != null && value != null) {
                    copy.put(key, value);
                }
            });
        }
        return copy;
    }
}

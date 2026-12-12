package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeaverconfig.data.config.DBeaverCipherConfig;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class DbeaverWorkspaceFixture {

    public static final String MAIN_DATA_SOURCES_FILE = "data-sources.json";

    private static final String DBEAVER_FOLDER = ".dbeaver";
    private static final String CREDENTIALS_FILE = "credentials-config.json";
    private static final int RANDOM_PREFIX_LENGTH = 16;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Path root;
    private final Map<String, ProjectFixture> projects = new LinkedHashMap<>();

    public DbeaverWorkspaceFixture(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    public ProjectFixture project(String name) {
        return projects.computeIfAbsent(name, ProjectFixture::new);
    }

    public Path dbeaverFolder(String project) {
        return root.resolve(project).resolve(DBEAVER_FOLDER);
    }

    public void write() {
        try {
            for (ProjectFixture project : projects.values()) {
                project.write(dbeaverFolder(project.name));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("could not encrypt the credentials fixture", e);
        }
    }

    public static final class ProjectFixture {

        private final String name;
        private final List<ConnectionFixture> connections = new ArrayList<>();

        private ProjectFixture(String name) {
            this.name = name;
        }

        public ConnectionFixture connection(String id) {
            ConnectionFixture connection = new ConnectionFixture(this, id);
            connections.add(connection);
            return connection;
        }

        private void write(Path dbeaverFolder) throws IOException, GeneralSecurityException {
            Files.createDirectories(dbeaverFolder);
            Map<String, Map<String, Object>> files = new LinkedHashMap<>();
            Map<String, Object> credentials = new LinkedHashMap<>();
            for (ConnectionFixture connection : connections) {
                files.computeIfAbsent(connection.file, file -> new LinkedHashMap<>()).put(connection.id, connection.dataSource());
                connection.credentials().ifPresent(secret -> credentials.put(connection.id, secret));
            }
            for (Map.Entry<String, Map<String, Object>> file : files.entrySet()) {
                Files.writeString(dbeaverFolder.resolve(file.getKey()), JSON.writeValueAsString(Map.of("connections", file.getValue())));
            }
            if (!credentials.isEmpty()) {
                Files.write(dbeaverFolder.resolve(CREDENTIALS_FILE), encrypt(JSON.writeValueAsBytes(credentials)));
            }
        }

        private static byte[] encrypt(byte[] json) throws GeneralSecurityException {
            byte[] plain = new byte[RANDOM_PREFIX_LENGTH + json.length];
            byte[] prefix = new byte[RANDOM_PREFIX_LENGTH];
            new SecureRandom().nextBytes(prefix);
            System.arraycopy(prefix, 0, plain, 0, RANDOM_PREFIX_LENGTH);
            System.arraycopy(json, 0, plain, RANDOM_PREFIX_LENGTH, json.length);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(
                    Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(HexFormat.of().parseHex(DBeaverCipherConfig.DEFAULT_KEY), "AES"),
                    new IvParameterSpec(HexFormat.of().parseHex(DBeaverCipherConfig.DEFAULT_IV_KEY))
            );
            return cipher.doFinal(plain);
        }
    }

    public static final class ConnectionFixture {

        private final ProjectFixture project;
        private final String id;
        private final Map<String, Object> configuration = new LinkedHashMap<>();
        private final Map<String, String> properties = new LinkedHashMap<>();
        private String file = MAIN_DATA_SOURCES_FILE;
        private String name;
        private String provider = "postgresql";
        private String driver = "postgres-jdbc";
        private boolean savePassword = true;
        private String user;
        private String password;

        private ConnectionFixture(ProjectFixture project, String id) {
            this.project = project;
            this.id = id;
            this.name = id;
        }

        public ConnectionFixture name(String value) {
            name = value;
            return this;
        }

        public ConnectionFixture provider(String value) {
            provider = value;
            return this;
        }

        public ConnectionFixture driver(String value) {
            driver = value;
            return this;
        }

        public ConnectionFixture url(String value) {
            configuration.put("url", value);
            return this;
        }

        public ConnectionFixture host(String value) {
            configuration.put("host", value);
            return this;
        }

        public ConnectionFixture port(String value) {
            configuration.put("port", value);
            return this;
        }

        public ConnectionFixture database(String value) {
            configuration.put("database", value);
            return this;
        }

        public ConnectionFixture configuration(String key, Object value) {
            configuration.put(key, value);
            return this;
        }

        public ConnectionFixture property(String key, String value) {
            properties.put(key, value);
            return this;
        }

        public ConnectionFixture sshTunnel(boolean enabled) {
            configuration.put("handlers", Map.of("ssh_tunnel", Map.of(
                    "enabled", enabled,
                    "save-password", true,
                    "properties", Map.of("host", "bastion", "port", "22", "authType", "PASSWORD")
            )));
            return this;
        }

        public ConnectionFixture user(String value) {
            user = value;
            return this;
        }

        public ConnectionFixture password(String value) {
            password = value;
            return this;
        }

        public ConnectionFixture savePassword(boolean value) {
            savePassword = value;
            return this;
        }

        public ConnectionFixture inFile(String value) {
            file = value;
            return this;
        }

        public ProjectFixture and() {
            return project;
        }

        private Map<String, Object> dataSource() {
            Map<String, Object> fullConfiguration = new LinkedHashMap<>(configuration);
            fullConfiguration.putIfAbsent("configurationType", configuration.containsKey("url") ? "URL" : "MANUAL");
            fullConfiguration.put("properties", properties);
            Map<String, Object> dataSource = new LinkedHashMap<>();
            dataSource.put("provider", provider);
            dataSource.put("driver", driver);
            dataSource.put("name", name);
            dataSource.put("save-password", savePassword);
            dataSource.put("configuration", fullConfiguration);
            return dataSource;
        }

        private Optional<Map<String, Object>> credentials() {
            Map<String, Object> secret = new LinkedHashMap<>();
            if (user != null) {
                secret.put("user", user);
            }
            if (password != null && savePassword) {
                secret.put("password", password);
            }
            return secret.isEmpty() ? Optional.empty() : Optional.of(Map.of("#connection", secret));
        }
    }
}

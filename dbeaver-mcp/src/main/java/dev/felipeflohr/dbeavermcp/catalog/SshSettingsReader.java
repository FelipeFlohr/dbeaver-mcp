package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeaverconfig.data.auth.DBeaverAuthJumpServer;
import dev.felipeflohr.dbeaverconfig.data.auth.DBeaverAuthSSHTunnel;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfigurationHandlers;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfigurationSSHTunnelHandler;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverConnectionConfigurationSSHTunnelProperties;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverSSHAuthType;
import dev.felipeflohr.dbeaverconfig.data.datasource.DBeaverSSHJumpServer;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

final class SshSettingsReader {

    private static final int DEFAULT_SSH_PORT = 22;

    private SshSettingsReader() {
    }

    static Optional<SshSettings> read(@Nullable DBeaverConnectionConfigurationHandlers handlers, @Nullable DBeaverAuthSSHTunnel secrets) {
        DBeaverConnectionConfigurationSSHTunnelHandler tunnel = handlers == null ? null : handlers.getSshTunnel();
        if (tunnel == null || !tunnel.isEnabled() || tunnel.getProperties() == null) {
            return Optional.empty();
        }
        SavedSecrets saved = SavedSecrets.of(tunnel.isSavePassword() ? secrets : null);
        String user = secrets == null ? "" : Objects.requireNonNullElse(secrets.getUser(), "");
        DBeaverConnectionConfigurationSSHTunnelProperties properties = tunnel.getProperties();
        List<SshHop> hops = new ArrayList<>();
        for (DBeaverSSHJumpServer jump : properties.getJumpServers()) {
            SshAuth auth = auth(jump.authTypeValue(), jump.keyPath(), saved.jumpServer(jump.index()));
            hops.add(new SshHop(jump.host(), port(jump.port()), Objects.requireNonNullElse(jump.user(), user), auth));
        }
        SshAuth auth = auth(properties.getAuthTypeValue(), properties.getKeyPath(), saved.finalServer());
        hops.add(new SshHop(properties.getHost(), port(properties.getPort()), user, auth));
        return Optional.of(new SshSettings(hops));
    }

    private static SshAuth auth(Optional<DBeaverSSHAuthType> type, @Nullable String keyPath, Optional<String> secret) {
        return switch (type.orElse(DBeaverSSHAuthType.PASSWORD)) {
            case PASSWORD -> new Password(secret);
            case PUBLIC_KEY -> new Key(keyPath == null || keyPath.isBlank() ? null : Path.of(keyPath), secret);
            case AGENT -> new Agent();
        };
    }

    private static int port(int port) {
        return port > 0 ? port : DEFAULT_SSH_PORT;
    }

    private record SavedSecrets(
            Optional<String> finalServer,
            Map<Integer, DBeaverAuthJumpServer> jumpServers
    ) {

        static SavedSecrets of(@Nullable DBeaverAuthSSHTunnel secrets) {
            if (secrets == null) {
                return new SavedSecrets(Optional.empty(), Map.of());
            }
            return new SavedSecrets(Optional.ofNullable(secrets.getPassword()), secrets.getJumpServerCredentials());
        }

        Optional<String> jumpServer(int index) {
            return Optional.ofNullable(jumpServers.get(index)).map(DBeaverAuthJumpServer::password);
        }
    }
}

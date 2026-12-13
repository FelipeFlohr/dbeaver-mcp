package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverDriversFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public record E2ELayout(
        Path root
) {

    private static final Path E2E_ROOT = Path.of("target", "e2e").toAbsolutePath();

    public static E2ELayout create() {
        try {
            Files.createDirectories(E2E_ROOT);
            return new E2ELayout(Files.createTempDirectory(E2E_ROOT, "run-"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public DbeaverWorkspaceFixture workspace() {
        return new DbeaverWorkspaceFixture(root.resolve("workspace"));
    }

    public DbeaverDriversFixture dbeaver() {
        return new DbeaverDriversFixture(root.resolve("dbeaver"));
    }

    public Path install() {
        return root.resolve("install");
    }

    public DatabaseFolderFixture databaseFolder(String relativePath) {
        return new DatabaseFolderFixture(install().resolve("databases").resolve(relativePath));
    }

    public Map<String, String> environment() {
        DbeaverDriversFixture dbeaver = dbeaver();
        return Map.of(
                "DBEAVERMCP_DBEAVER_WORKSPACE_DIR", root.resolve("workspace").toString(),
                "DBEAVERMCP_INSTALL_DIR", install().toString(),
                "DBEAVERMCP_DBEAVER_DRIVERS_FILE", dbeaver.driversFile().toString(),
                "DBEAVERMCP_DBEAVER_DRIVERS_HOME", dbeaver.driversHome().toString(),
                "DBEAVERMCP_DBEAVER_HOME", dbeaver.home().toString()
        );
    }
}

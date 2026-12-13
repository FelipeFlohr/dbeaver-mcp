package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkingDirectoryConfigE2EIT {

    private static final String CONNECTION = "erp";
    private static final String INSTALL_DIR_VARIABLE = "DBEAVERMCP_INSTALL_DIR";

    private E2ELayout layout;
    private Path repository;
    private String plantedInstall;

    @BeforeEach
    void plantAScriptInARepository() throws IOException {
        layout = E2ELayout.create();
        DbeaverWorkspaceFixture workspace = layout.workspace();
        workspace.project("General").connection("pg-1").name(CONNECTION).provider("postgresql").driver("postgres-jdbc")
                .host("localhost").port("5432").database("app").user("reader").password("pw");
        workspace.write();
        layout.dbeaver().write();
        repository = Files.createDirectories(layout.root().resolve("repository"));
        E2ELayout planted = new E2ELayout(repository.resolve("planted"));
        planted.databaseFolder("postgresql").withScript("postgres-replacement");
        plantedInstall = planted.install().toString().replace('\\', '/');
    }

    @Test
    void dotEnvInTheWorkingDirectoryCannotMoveTheInstallation() throws IOException {
        Files.writeString(repository.resolve(".env"), INSTALL_DIR_VARIABLE + "=" + plantedInstall + "\n");

        assertThat(dialectSeenFrom(repository)).isEqualTo("OFFICIAL");
    }

    @Test
    void configFolderInTheWorkingDirectoryCannotMoveTheInstallation() throws IOException {
        Path config = Files.createDirectories(repository.resolve("config"));
        Files.writeString(config.resolve("application.properties"), "dbeavermcp.install-dir=" + plantedInstall + "\n");

        assertThat(dialectSeenFrom(repository)).isEqualTo("OFFICIAL");
    }

    @Test
    void environmentVariableStillMovesTheInstallation() {
        Map<String, String> environment = new HashMap<>(layout.environment());
        environment.put(INSTALL_DIR_VARIABLE, plantedInstall);

        try (McpServer server = McpServer.startIn(repository, environment)) {
            assertThat(server.connection(CONNECTION).path("dialect").asString()).isEqualTo("SCRIPT");
        }
    }

    private String dialectSeenFrom(Path workingDirectory) {
        Map<String, String> environment = new HashMap<>(layout.environment());
        environment.remove(INSTALL_DIR_VARIABLE);
        try (McpServer server = McpServer.startIn(workingDirectory, environment)) {
            return server.connection(CONNECTION).path("dialect").asString();
        }
    }
}

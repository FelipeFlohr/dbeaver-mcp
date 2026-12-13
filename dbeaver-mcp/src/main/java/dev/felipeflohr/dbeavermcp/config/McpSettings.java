package dev.felipeflohr.dbeavermcp.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.nio.file.Path;
import java.util.Optional;

@ConfigMapping(prefix = "dbeavermcp")
public interface McpSettings {

    Optional<Path> installDir();

    Dbeaver dbeaver();

    Query query();

    Ssh ssh();

    interface Dbeaver {

        Optional<Path> workspaceDir();

        Optional<Path> driversFile();

        Optional<Path> driversHome();

        Optional<Path> home();
    }

    interface Query {

        @WithDefault("200")
        int defaultMaxRows();

        @WithDefault("5000")
        int maxRowsCeiling();

        @WithDefault("30")
        int timeoutSeconds();

        @WithDefault("50")
        int maxStatements();

        @WithDefault("65536")
        int maxValueLength();
    }

    interface Ssh {

        @WithDefault("15")
        int connectTimeoutSeconds();
    }
}

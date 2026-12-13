package dev.felipeflohr.dbeavermcp.driver;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DriversFileLocationTest {

    private static final Path DBEAVER_DEFAULT = Path.of("DBeaverData", "workspace6", ".metadata", ".config", "drivers.xml");
    private static final Path WORKSPACE = Path.of("portable", "workspace");
    private static final Path CONFIGURED = Path.of("custom", "drivers.xml");

    @Test
    void configuredDriversFileWins() {
        assertThat(DriversFileLocation.resolve(Optional.of(CONFIGURED), Optional.of(WORKSPACE), DBEAVER_DEFAULT))
                .isEqualTo(CONFIGURED);
    }

    @Test
    void configuredWorkspaceHoldsTheDriversFile() {
        assertThat(DriversFileLocation.resolve(Optional.empty(), Optional.of(WORKSPACE), DBEAVER_DEFAULT))
                .isEqualTo(WORKSPACE.resolve(".metadata").resolve(".config").resolve("drivers.xml"));
    }

    @Test
    void dbeaverDefaultWhenNothingIsConfigured() {
        assertThat(DriversFileLocation.resolve(Optional.empty(), Optional.empty(), DBEAVER_DEFAULT))
                .isEqualTo(DBEAVER_DEFAULT);
    }
}

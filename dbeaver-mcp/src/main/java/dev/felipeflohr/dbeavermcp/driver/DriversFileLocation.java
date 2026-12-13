package dev.felipeflohr.dbeavermcp.driver;

import java.nio.file.Path;
import java.util.Optional;

public final class DriversFileLocation {

    private static final Path DRIVERS_FILE_IN_WORKSPACE = Path.of(".metadata", ".config", "drivers.xml");

    private DriversFileLocation() {
    }

    public static Path resolve(Optional<Path> configuredDriversFile, Optional<Path> configuredWorkspace, Path dbeaverDefault) {
        return configuredDriversFile
                .or(() -> configuredWorkspace.map(workspace -> workspace.resolve(DRIVERS_FILE_IN_WORKSPACE)))
                .orElse(dbeaverDefault);
    }
}

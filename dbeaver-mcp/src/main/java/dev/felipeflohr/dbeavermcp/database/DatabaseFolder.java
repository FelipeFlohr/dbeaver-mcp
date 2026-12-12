package dev.felipeflohr.dbeavermcp.database;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public record DatabaseFolder(
        Path path,
        Optional<Path> script,
        List<Path> jars
) {

    public DatabaseFolder {
        jars = List.copyOf(jars);
    }
}

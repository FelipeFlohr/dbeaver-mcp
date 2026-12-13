package dev.felipeflohr.dbeavermcp.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public final class Examples {

    private static final Path DATABASES = Path.of("..", "examples", "databases").toAbsolutePath().normalize();
    private static final String SCRIPT = "dialect.groovy";

    private Examples() {
    }

    public static Path dialect(String database) {
        Path script = DATABASES.resolve(database).resolve(SCRIPT);
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException(script + " is missing");
        }
        return script;
    }

    public static List<String> databases() {
        if (!Files.isDirectory(DATABASES)) {
            return List.of();
        }
        try (Stream<Path> folders = Files.list(DATABASES)) {
            return folders
                    .filter(folder -> Files.isRegularFile(folder.resolve(SCRIPT)))
                    .map(folder -> folder.getFileName().toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

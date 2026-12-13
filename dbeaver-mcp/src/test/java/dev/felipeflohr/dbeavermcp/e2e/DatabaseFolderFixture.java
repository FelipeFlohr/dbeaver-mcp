package dev.felipeflohr.dbeavermcp.e2e;

import dev.felipeflohr.dbeavermcp.testsupport.Examples;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public record DatabaseFolderFixture(
        Path path
) {

    private static final String SCRIPT = "dialect.groovy";

    public DatabaseFolderFixture withDriver(Path jar) {
        copy(jar, path.resolve(jar.getFileName()));
        return this;
    }

    public DatabaseFolderFixture withExample(String database) {
        copy(Examples.dialect(database), path.resolve(SCRIPT));
        return this;
    }

    public DatabaseFolderFixture withScript(String name) {
        String resource = "/scripts/" + name + "/" + SCRIPT;
        try (InputStream script = DatabaseFolderFixture.class.getResourceAsStream(resource)) {
            if (script == null) {
                throw new IllegalArgumentException("No test script " + resource);
            }
            Files.createDirectories(path);
            Files.copy(script, path.resolve(SCRIPT), StandardCopyOption.REPLACE_EXISTING);
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void copy(Path source, Path target) {
        try {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

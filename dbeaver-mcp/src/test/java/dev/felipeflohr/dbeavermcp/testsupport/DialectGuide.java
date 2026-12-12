package dev.felipeflohr.dbeavermcp.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DialectGuide {

    private static final Path GUIDE = Path.of("..", "docs", "dialects.md").toAbsolutePath().normalize();
    private static final Pattern GROOVY_BLOCK = Pattern.compile("```groovy\\R(.*?)```", Pattern.DOTALL);

    private DialectGuide() {
    }

    public static List<String> groovyBlocks() {
        Matcher matcher = GROOVY_BLOCK.matcher(read());
        return matcher.results().map(result -> result.group(1)).toList();
    }

    private static String read() {
        try {
            return Files.readString(GUIDE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

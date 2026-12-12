package dev.felipeflohr.dbeavermcp.testsupport;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

public final class TestJars {

    private static final String JAVA_SUFFIX = ".java";

    private TestJars() {
    }

    public static Path build(Path directory, String jarName, Map<String, String> sourcesByClassName) {
        try {
            Path sources = Files.createTempDirectory(directory, "sources");
            Path classes = Files.createTempDirectory(directory, "classes");
            compile(writeSources(sources, sourcesByClassName), classes);
            return pack(classes, directory.resolve(jarName));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> writeSources(Path sources, Map<String, String> sourcesByClassName) throws IOException {
        List<String> files = new ArrayList<>();
        for (Map.Entry<String, String> source : sourcesByClassName.entrySet()) {
            Path file = sources.resolve(source.getKey().replace('.', '/') + JAVA_SUFFIX);
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue());
            files.add(file.toString());
        }
        return files;
    }

    private static void compile(List<String> files, Path classes) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        List<String> arguments = new ArrayList<>(List.of("-d", classes.toString(), "-classpath", System.getProperty("java.class.path")));
        arguments.addAll(files);
        int status = compiler.run(null, null, null, arguments.toArray(String[]::new));
        if (status != 0) {
            throw new IllegalStateException("test sources did not compile: " + files);
        }
    }

    private static Path pack(Path classes, Path jar) throws IOException {
        try (OutputStream output = Files.newOutputStream(jar);
             JarOutputStream jarOutput = new JarOutputStream(output);
             Stream<Path> files = Files.walk(classes)
        ) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                jarOutput.putNextEntry(new JarEntry(classes.relativize(file).toString().replace('\\', '/')));
                jarOutput.write(Files.readAllBytes(file));
                jarOutput.closeEntry();
            }
        }
        return jar;
    }
}

package dev.felipeflohr.dbeavermcp.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class DbeaverDriversFixture {

    private static final String PLUGIN_PREFIX = "org.jkiss.dbeaver.ext.";

    private final Path root;
    private final Map<String, List<String>> builtInDriversByProvider = new LinkedHashMap<>();
    private final Map<String, List<String>> downloadedDriversByProvider = new LinkedHashMap<>();

    public DbeaverDriversFixture(Path root) {
        this.root = root;
    }

    public Path home() {
        return root.resolve("dbeaver");
    }

    public Path driversFile() {
        return root.resolve("drivers.xml");
    }

    public Path driversHome() {
        return root.resolve("drivers");
    }

    public DbeaverDriversFixture builtIn(String provider, String driver, String className) {
        builtInDriversByProvider.computeIfAbsent(provider, key -> new ArrayList<>()).add("""
                <driver id="%s" label="%s" class="%s" sampleURL="jdbc:fake://{host}"/>
                """.formatted(driver, driver, className));
        return this;
    }

    public DbeaverDriversFixture downloaded(String provider, String driver, String className, List<Path> jars) {
        String classAttribute = className == null ? "" : " class=\"" + className + "\"";
        String files = jars.stream()
                .map(jar -> "<file id=\"%s\" path=\"%s\"/>".formatted(jar.getFileName(), jar.toAbsolutePath().toString().replace('\\', '/')))
                .collect(Collectors.joining());
        downloadedDriversByProvider.computeIfAbsent(provider, key -> new ArrayList<>()).add("""
                <driver id="%s" name="%s"%s custom="false"><library type="jar" path="maven:/%s">%s</library></driver>
                """.formatted(driver, driver, classAttribute, driver, files));
        return this;
    }

    public DbeaverDriversFixture write() {
        try {
            Files.createDirectories(root);
            writePlugins();
            writeDriversFile();
            Files.createDirectories(driversHome());
            return this;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writePlugins() throws IOException {
        for (Map.Entry<String, List<String>> provider : builtInDriversByProvider.entrySet()) {
            Path plugin = Files.createDirectories(home().resolve("plugins").resolve(PLUGIN_PREFIX + provider.getKey()));
            Files.writeString(plugin.resolve("plugin.xml"), """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <plugin>
                        <extension point="org.jkiss.dbeaver.dataSourceProvider">
                            <datasource id="%s" class="org.example.Provider">
                                <drivers managable="true">%s</drivers>
                            </datasource>
                        </extension>
                    </plugin>
                    """.formatted(provider.getKey(), String.join("", provider.getValue())));
        }
    }

    private void writeDriversFile() throws IOException {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><drivers>");
        for (Map.Entry<String, List<String>> provider : downloadedDriversByProvider.entrySet()) {
            xml.append("<provider id=\"").append(provider.getKey()).append("\">")
                    .append(String.join("", provider.getValue()))
                    .append("</provider>");
        }
        Files.writeString(driversFile(), xml.append("</drivers>").toString());
    }
}

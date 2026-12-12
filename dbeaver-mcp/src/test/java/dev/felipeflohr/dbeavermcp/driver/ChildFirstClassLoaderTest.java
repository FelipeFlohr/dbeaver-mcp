package dev.felipeflohr.dbeavermcp.driver;

import dev.felipeflohr.dbeavermcp.testsupport.FakeDriverSources;
import dev.felipeflohr.dbeavermcp.testsupport.TestJars;
import dev.felipeflohr.dbpeek.api.Dialect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChildFirstClassLoaderTest {

    @TempDir
    private Path directory;

    @Test
    void loadsClassesFromTheJarBeforeTheParent() throws Exception {
        Path childJar = TestJars.build(directory, "child.jar", FakeDriverSources.driverAndValue());
        Path parentJar = TestJars.build(directory, "parent.jar", FakeDriverSources.driverAndValue());

        try (URLClassLoader parent = new URLClassLoader(new URL[] {parentJar.toUri().toURL()}, getClass().getClassLoader());
             ChildFirstClassLoader child = new ChildFirstClassLoader("driver:test/fake", List.of(childJar), parent)
        ) {
            assertThat(child.loadClass(FakeDriverSources.VALUE_CLASS).getClassLoader()).isSameAs(child);
            assertThat(parent.loadClass(FakeDriverSources.VALUE_CLASS).getClassLoader()).isSameAs(parent);
        }
    }

    @Test
    void alwaysDelegatesDialectApiToTheParent() throws Exception {
        Path jar = TestJars.build(directory, "shadow.jar", Map.of(
                "dev.felipeflohr.dbpeek.api.Dialect", "package dev.felipeflohr.dbpeek.api; public interface Dialect {}"
        ));

        try (ChildFirstClassLoader child = new ChildFirstClassLoader("driver:test/shadow", List.of(jar), getClass().getClassLoader())) {
            assertThat(child.loadClass(Dialect.class.getName())).isSameAs(Dialect.class);
        }
    }

    @Test
    void findsResourcesInTheJarBeforeTheParent() throws Exception {
        Path jar = TestJars.build(directory, "resources.jar", FakeDriverSources.driverAndValue());
        Files.writeString(directory.resolve("marker.txt"), "parent");

        try (URLClassLoader parent = new URLClassLoader(new URL[] {directory.toUri().toURL()}, null);
             ChildFirstClassLoader child = new ChildFirstClassLoader("driver:test/resources", List.of(jar), parent)
        ) {
            assertThat(child.getResource("com/example/fake/FakeValue.class")).asString().startsWith("jar:");
            assertThat(child.getResource("marker.txt")).isNotNull();
        }
    }
}

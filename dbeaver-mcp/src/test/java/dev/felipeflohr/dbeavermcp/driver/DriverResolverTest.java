package dev.felipeflohr.dbeavermcp.driver;

import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverDriversFixture;
import dev.felipeflohr.dbeavermcp.testsupport.FakeDriverSources;
import dev.felipeflohr.dbeavermcp.testsupport.TestJars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.Driver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DriverResolverTest {

    private static final String POSTGRES_DRIVER = "org.postgresql.Driver";

    @TempDir
    private Path root;

    private DriverResolver resolver;

    @AfterEach
    void closeResolver() {
        if (resolver != null) {
            resolver.close();
        }
    }

    @Test
    void officialUsesTheEmbeddedDriver() throws DriverNotFoundException {
        ResolvedDriver resolved = resolver(new DbeaverDriversFixture(root).write())
                .resolve(entry("General", "pg", "postgresql", "postgres-jdbc"), Optional.empty());

        assertThat(resolved.source()).isEqualTo(DriverSource.EMBEDDED);
        assertThat(resolved.className()).isEqualTo(POSTGRES_DRIVER);
        assertThat(resolved.driver()).isInstanceOf(Driver.class);
        assertThat(resolved.jars()).isEmpty();
    }

    @Test
    void jarsInTheFolderOverrideTheOfficialDriver() throws Exception {
        Path folder = Files.createDirectories(root.resolve("databases/postgresql"));
        Path jar = TestJars.build(folder, "pgjdbc-fork.jar", FakeDriverSources.driver(POSTGRES_DRIVER));

        ResolvedDriver resolved = resolver(new DbeaverDriversFixture(root).write())
                .resolve(entry("General", "pg", "postgresql", "postgres-jdbc"), Optional.of(new DatabaseFolder(folder, Optional.empty(), List.of(jar))));

        assertThat(resolved.source()).isEqualTo(DriverSource.OVERRIDE);
        assertThat(resolved.driver().getClass().getName()).isEqualTo(POSTGRES_DRIVER);
        assertThat(resolved.driver().getClass()).isNotEqualTo(Driver.class);
        assertThat(resolved.driver().getClass().getClassLoader()).isSameAs(resolved.classLoader());
        assertThat(resolved.classLoader().getName()).isEqualTo("driver:postgresql/postgres-jdbc");
        assertThat(resolved.jars()).containsExactly(jar);
    }

    @Test
    void communityUsesDbeaverDownloadedJars() throws DriverNotFoundException {
        Path jar = TestJars.build(root, "mysql-fake.jar", FakeDriverSources.driverAndValue());
        DbeaverDriversFixture dbeaver = new DbeaverDriversFixture(root)
                .downloaded("mysql", "mysql8", FakeDriverSources.DRIVER_CLASS, List.of(jar))
                .write();

        ResolvedDriver resolved = resolver(dbeaver).resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty());

        assertThat(resolved.source()).isEqualTo(DriverSource.DBEAVER);
        assertThat(resolved.className()).isEqualTo(FakeDriverSources.DRIVER_CLASS);
        assertThat(resolved.driver().getClass().getName()).isEqualTo(FakeDriverSources.DRIVER_CLASS);
        assertThat(resolved.jars()).containsExactly(jar);
    }

    @Test
    void communityWithoutJarsFailsWithGuidance() {
        DriverResolver resolver = resolver(new DbeaverDriversFixture(root).write());

        assertThatThrownBy(() -> resolver.resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty()))
                .isInstanceOf(DriverNotFoundException.class)
                .hasMessageContaining("mysql/mysql8")
                .hasMessageContaining("open the connection once in DBeaver")
                .hasMessageContaining("databases/mysql/mysql8");
    }

    @Test
    void missingJarFileOnDiskCountsAsNotFound() {
        DbeaverDriversFixture dbeaver = new DbeaverDriversFixture(root)
                .downloaded("mysql", "mysql8", FakeDriverSources.DRIVER_CLASS, List.of(root.resolve("deleted.jar")))
                .write();

        assertThatThrownBy(() -> resolver(dbeaver).resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty()))
                .isInstanceOf(DriverNotFoundException.class)
                .hasMessageContaining("deleted.jar");
    }

    @Test
    void sameJarsShareOneClassLoader() throws DriverNotFoundException {
        Path jar = TestJars.build(root, "mysql-fake.jar", FakeDriverSources.driverAndValue());
        DriverResolver resolver = resolver(new DbeaverDriversFixture(root)
                .downloaded("mysql", "mysql8", FakeDriverSources.DRIVER_CLASS, List.of(jar))
                .write());

        ResolvedDriver first = resolver.resolve(entry("General", "orders", "mysql", "mysql8"), Optional.empty());
        ResolvedDriver second = resolver.resolve(entry("Clients", "billing", "mysql", "mysql8"), Optional.empty());

        assertThat(second.classLoader()).isSameAs(first.classLoader());
    }

    @Test
    void classNameComesFromPluginWhenDriversXmlLacksIt() throws DriverNotFoundException {
        Path jar = TestJars.build(root, "mysql-fake.jar", FakeDriverSources.driverAndValue());
        DbeaverDriversFixture dbeaver = new DbeaverDriversFixture(root)
                .builtIn("mysql", "mysql8", FakeDriverSources.DRIVER_CLASS)
                .downloaded("mysql", "mysql8", null, List.of(jar))
                .write();

        ResolvedDriver resolved = resolver(dbeaver).resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty());

        assertThat(resolved.className()).isEqualTo(FakeDriverSources.DRIVER_CLASS);
    }

    @Test
    void overrideOfCommunityDatabaseWithoutKnownClassFails() throws Exception {
        Path folder = Files.createDirectories(root.resolve("databases/mysql"));
        Path jar = TestJars.build(folder, "mysql-fake.jar", FakeDriverSources.driverAndValue());
        DriverResolver resolver = resolver(new DbeaverDriversFixture(root).write());

        assertThatThrownBy(() -> resolver.resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.of(new DatabaseFolder(folder, Optional.empty(), List.of(jar)))))
                .isInstanceOf(DriverNotFoundException.class)
                .hasMessageContaining("driver class");
    }

    @Test
    void driverClassMissingFromTheJarsFails() {
        Path jar = TestJars.build(root, "empty.jar", FakeDriverSources.driver("com.example.other.OtherDriver"));
        DbeaverDriversFixture dbeaver = new DbeaverDriversFixture(root)
                .downloaded("mysql", "mysql8", FakeDriverSources.DRIVER_CLASS, List.of(jar))
                .write();

        assertThatThrownBy(() -> resolver(dbeaver).resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty()))
                .isInstanceOf(DriverNotFoundException.class)
                .hasMessageContaining(FakeDriverSources.DRIVER_CLASS);
    }

    private DriverResolver resolver(DbeaverDriversFixture dbeaver) {
        resolver = new DriverResolver(new DriverCatalog(dbeaver.driversFile(), dbeaver.driversHome(), Optional.of(dbeaver.home())));
        return resolver;
    }
}

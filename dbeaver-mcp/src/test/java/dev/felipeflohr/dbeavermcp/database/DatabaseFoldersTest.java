package dev.felipeflohr.dbeavermcp.database;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseFoldersTest {

    private static final String SCRIPT = "dialect.groovy";

    @TempDir
    private Path installDir;

    @Test
    void driverFolderWinsOverProviderFolderEntirely() throws IOException {
        Path provider = folder("databases/mysql");
        file(provider, SCRIPT);
        file(provider, "provider.jar");
        Path driver = folder("databases/mysql/mysql8");
        file(driver, "driver.jar");

        DatabaseFolder found = folders().find("mysql", "mysql8").orElseThrow();

        assertThat(found.path()).isEqualTo(driver);
        assertThat(found.script()).isEmpty();
        assertThat(found.jars()).containsExactly(driver.resolve("driver.jar"));
    }

    @Test
    void providerFolderAppliesToEveryDriverOfTheProvider() throws IOException {
        Path provider = folder("databases/mysql");
        file(provider, SCRIPT);

        assertThat(folders().find("mysql", "mysql8")).map(DatabaseFolder::path).contains(provider);
        assertThat(folders().find("mysql", "mariaDB")).map(DatabaseFolder::path).contains(provider);
    }

    @Test
    void genericProviderRequiresTheDriverSubfolder() throws IOException {
        file(folder("databases/generic"), SCRIPT);
        Path sqlite = folder("databases/generic/sqlite_jdbc");
        file(sqlite, SCRIPT);

        assertThat(folders().find("generic", "h2_embedded")).isEmpty();
        assertThat(folders().find("generic", "sqlite_jdbc")).map(DatabaseFolder::path).contains(sqlite);
    }

    @Test
    void folderWithOnlyJarsHasNoScript() throws IOException {
        Path provider = folder("databases/mysql");
        file(provider, "b.jar");
        file(provider, "a.jar");

        DatabaseFolder found = folders().find("mysql", "mysql8").orElseThrow();

        assertThat(found.script()).isEmpty();
        assertThat(found.jars()).containsExactly(provider.resolve("a.jar"), provider.resolve("b.jar"));
    }

    @Test
    void folderWithOnlyScriptHasNoJars() throws IOException {
        Path provider = folder("databases/mysql");
        file(provider, SCRIPT);

        DatabaseFolder found = folders().find("mysql", "mysql8").orElseThrow();

        assertThat(found.script()).contains(provider.resolve(SCRIPT));
        assertThat(found.jars()).isEmpty();
    }

    @Test
    void noInstallDirMeansNoFolders() throws IOException {
        file(folder("databases/mysql"), SCRIPT);

        assertThat(new DatabaseFolders(Optional.empty()).find("mysql", "mysql8")).isEmpty();
    }

    @Test
    void nonJarFilesAreIgnored() throws IOException {
        Path provider = folder("databases/mysql");
        file(provider, "driver.jar");
        file(provider, "README.md");
        file(folder("databases/mysql/nested"), "nested.jar");

        assertThat(folders().find("mysql", "mysql8").orElseThrow().jars()).containsExactly(provider.resolve("driver.jar"));
    }

    @Test
    void missingFoldersMeanNothingToLoad() {
        assertThat(folders().find("mysql", "mysql8")).isEmpty();
    }

    private DatabaseFolders folders() {
        return new DatabaseFolders(Optional.of(installDir));
    }

    private Path folder(String relative) throws IOException {
        return Files.createDirectories(installDir.resolve(relative));
    }

    private static void file(Path folder, String name) throws IOException {
        Files.writeString(folder.resolve(name), name);
    }
}

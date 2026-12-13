package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.driver.DriverSource;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;
import dev.felipeflohr.dbpeek.postgres.PostgresDialect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.Driver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class DialectResolverTest {

    private static final CatalogEntry POSTGRES = entry("General", "pg", "postgresql", "postgres-jdbc");
    private static final CatalogEntry SQLITE = entry("General", "local", "generic", "sqlite_jdbc");

    @TempDir
    private Path root;

    private final DialectResolver resolver = new DialectResolver();

    @Test
    void scriptWinsOverOfficial() throws Exception {
        DatabaseFolder folder = folderWithScript("postgresql", """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Custom extends GenericDialectScript {
                    Set<String> forbiddenFunctions() { ['custom_fn'] as Set }
                }
                new Custom()
                """);

        ResolvedDialect resolved = resolver.resolve(POSTGRES, Optional.of(folder), driver("org.postgresql.Driver"));

        assertThat(resolved.source()).isEqualTo(DialectSource.SCRIPT);
        assertThat(resolved.dialect().forbiddenFunctions()).containsExactly("custom_fn");
    }

    @Test
    void officialWhenNoScript() throws Exception {
        ResolvedDialect resolved = resolver.resolve(POSTGRES, Optional.empty(), driver("org.postgresql.Driver"));

        assertThat(resolved.source()).isEqualTo(DialectSource.OFFICIAL);
        assertThat(resolved.dialect()).isSameAs(PostgresDialect.INSTANCE);
    }

    @Test
    void folderWithOnlyJarsFallsBackToOfficial() throws Exception {
        DatabaseFolder jarsOnly = new DatabaseFolder(root, Optional.empty(), List.of(root.resolve("driver.jar")));

        assertThat(resolver.resolve(POSTGRES, Optional.of(jarsOnly), driver("org.postgresql.Driver")).dialect())
                .isSameAs(PostgresDialect.INSTANCE);
    }

    @Test
    void noDialectMessageNamesTheFolderToCreate() {
        assertThatThrownBy(() -> resolver.resolve(entry("General", "mysql", "mysql", "mysql8"), Optional.empty(), driver("com.mysql.cj.jdbc.Driver")))
                .isInstanceOf(NoDialectException.class)
                .hasMessage("no dialect for mysql/mysql8; create databases/mysql/dialect.groovy");
        assertThatThrownBy(() -> resolver.resolve(SQLITE, Optional.empty(), driver("org.sqlite.JDBC")))
                .isInstanceOf(NoDialectException.class)
                .hasMessage("no dialect for generic/sqlite_jdbc; create databases/generic/sqlite_jdbc/dialect.groovy");
    }

    @Test
    void minimalScriptBehavesLikeGenericDialect() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Minimal extends GenericDialectScript {}
                new Minimal()
                """);

        ResolvedDialect resolved = resolver.resolve(SQLITE, Optional.of(folder), driver("org.sqlite.JDBC"));

        assertThat(resolved.dialect().driverClassName()).isEqualTo("org.sqlite.JDBC");
        assertThat(resolved.dialect().forbiddenFunctions()).isEmpty();
        assertThat(resolved.dialect().connectionProperties()).isEmpty();
        assertThat(resolved.dialect().accepts("jdbc:sqlite:/tmp/app.db")).isTrue();
    }

    @Test
    void scriptCanDelegateToTheOfficialDialect() throws Exception {
        DatabaseFolder folder = folderWithScript("postgresql", """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Delegating extends GenericDialectScript {
                    Set<String> forbiddenFunctions() { official().orElseThrow().forbiddenFunctions() }
                }
                new Delegating()
                """);

        ResolvedDialect resolved = resolver.resolve(POSTGRES, Optional.of(folder), driver("org.postgresql.Driver"));

        assertThat(resolved.dialect().forbiddenFunctions()).isEqualTo(PostgresDialect.INSTANCE.forbiddenFunctions());
    }

    @Test
    void plainDialectScriptIsAccepted() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", """
                import dev.felipeflohr.dbpeek.api.Dialect

                class Plain implements Dialect {
                    String driverClassName() { 'org.sqlite.JDBC' }
                }
                new Plain()
                """);

        ResolvedDialect resolved = resolver.resolve(SQLITE, Optional.of(folder), driver("org.sqlite.JDBC"));

        assertThat(resolved.source()).isEqualTo(DialectSource.SCRIPT);
        assertThat(resolved.dialect().driverClassName()).isEqualTo("org.sqlite.JDBC");
    }

    @Test
    void changedScriptIsRecompiled() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", forbidding("first_fn"));
        ResolvedDriver sqlite = driver("org.sqlite.JDBC");
        assertThat(resolver.resolve(SQLITE, Optional.of(folder), sqlite).dialect().forbiddenFunctions()).containsExactly("first_fn");

        Path script = folder.script().orElseThrow();
        Files.writeString(script, forbidding("second_fn"));
        Files.setLastModifiedTime(script, FileTime.from(Instant.now().plusSeconds(5)));

        assertThat(resolver.resolve(SQLITE, Optional.of(folder), sqlite).dialect().forbiddenFunctions()).containsExactly("second_fn");
    }

    @Test
    void unchangedScriptIsCompiledOnce() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", forbidding("first_fn"));
        ResolvedDriver sqlite = driver("org.sqlite.JDBC");

        assertThat(resolver.resolve(SQLITE, Optional.of(folder), sqlite).dialect())
                .isSameAs(resolver.resolve(SQLITE, Optional.of(folder), sqlite).dialect());
    }

    @Test
    void scriptConnectionPropertiesAreKept() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Sqlite extends GenericDialectScript {
                    Map<String, String> connectionProperties() { ['open_mode': '1'] }
                }
                new Sqlite()
                """);

        ResolvedDialect resolved = resolver.resolve(SQLITE, Optional.of(folder), driver("org.sqlite.JDBC"));

        assertThat(resolved.dialect().connectionProperties()).isEqualTo(Map.of("open_mode", "1"));
    }

    @Test
    void brokenScriptReportsItsPath() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", "this is not groovy {");

        assertThatThrownBy(() -> resolver.resolve(SQLITE, Optional.of(folder), driver("org.sqlite.JDBC")))
                .isInstanceOf(ScriptCompilationException.class)
                .hasMessageContaining("dialect.groovy");
    }

    @Test
    void unchangedBrokenScriptIsCompiledOnce() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", "this is not groovy {");
        ResolvedDriver sqlite = driver("org.sqlite.JDBC");

        assertThat(compilationFailure(folder, sqlite)).isSameAs(compilationFailure(folder, sqlite));
    }

    @Test
    void fixedScriptIsRecompiled() throws Exception {
        DatabaseFolder folder = folderWithScript("generic/sqlite_jdbc", "this is not groovy {");
        ResolvedDriver sqlite = driver("org.sqlite.JDBC");
        compilationFailure(folder, sqlite);

        Path script = folder.script().orElseThrow();
        Files.writeString(script, forbidding("fixed_fn"));
        Files.setLastModifiedTime(script, FileTime.from(Instant.now().plusSeconds(5)));

        assertThat(resolver.resolve(SQLITE, Optional.of(folder), sqlite).dialect().forbiddenFunctions()).containsExactly("fixed_fn");
    }

    private Throwable compilationFailure(DatabaseFolder folder, ResolvedDriver driver) {
        return catchThrowableOfType(ScriptCompilationException.class, () -> resolver.resolve(SQLITE, Optional.of(folder), driver));
    }

    private DatabaseFolder folderWithScript(String relative, String source) throws IOException {
        Path folder = Files.createDirectories(root.resolve("databases").resolve(relative));
        Path script = Files.writeString(folder.resolve("dialect.groovy"), source);
        return new DatabaseFolder(folder, Optional.of(script), List.of());
    }

    private static String forbidding(String function) {
        return """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Versioned extends GenericDialectScript {
                    Set<String> forbiddenFunctions() { ['%s'] as Set }
                }
                new Versioned()
                """.formatted(function);
    }

    private static ResolvedDriver driver(String className) {
        return new ResolvedDriver(new Driver(), className, DialectResolverTest.class.getClassLoader(), DriverSource.EMBEDDED, List.of());
    }
}

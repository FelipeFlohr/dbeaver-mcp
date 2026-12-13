package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.driver.ChildFirstClassLoader;
import dev.felipeflohr.dbeavermcp.testsupport.FakeDriverSources;
import dev.felipeflohr.dbeavermcp.testsupport.TestJars;
import dev.felipeflohr.dbpeek.api.Column;
import dev.felipeflohr.dbpeek.api.Dialect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScriptCompilerTest {

    @TempDir
    private Path directory;

    private ChildFirstClassLoader driverLoader;

    private final ScriptCompiler compiler = new ScriptCompiler();

    @BeforeEach
    void createDriverLoader() {
        Path jar = TestJars.build(directory, "fake.jar", FakeDriverSources.driverAndValue());
        driverLoader = new ChildFirstClassLoader("driver:test/fake", List.of(jar), getClass().getClassLoader());
    }

    @AfterEach
    void closeDriverLoader() throws IOException {
        driverLoader.close();
    }

    @Test
    void scriptCanImportAndUseDriverClasses() throws Exception {
        Path script = script("""
                import com.example.fake.FakeValue
                import dev.felipeflohr.dbpeek.api.Column
                import dev.felipeflohr.dbpeek.api.Dialect
                import java.sql.Connection

                new Dialect() {
                    String driverClassName() { 'com.example.fake.FakeDriver' }

                    Object normalizeValue(Object value, Column column, Connection connection) {
                        value instanceof FakeValue ? 'converted ' + value : value
                    }
                }
                """);
        Object driverValue = driverLoader.loadClass(FakeDriverSources.VALUE_CLASS).getConstructor().newInstance();

        Dialect dialect = compiler.compile(script, driverLoader);

        assertThat(dialect.driverClassName()).isEqualTo(FakeDriverSources.DRIVER_CLASS);
        assertThat(dialect.normalizeValue(driverValue, new Column("v", "fake", Types.OTHER), null)).isEqualTo("converted fake value");
        assertThat(dialect.normalizeValue("plain", new Column("v", "fake", Types.OTHER), null)).isEqualTo("plain");
    }

    @Test
    void scriptReturningSomethingElseFails() throws IOException {
        Path script = script("'not a dialect'");

        assertThatThrownBy(() -> compiler.compile(script, driverLoader))
                .isInstanceOf(ScriptCompilationException.class)
                .hasMessageContaining("script must return a Dialect, got java.lang.String")
                .hasMessageContaining(script.toString());
    }

    @Test
    void syntaxErrorIsReportedWithFileName() throws IOException {
        Path script = script("new Dialect( {");

        assertThatThrownBy(() -> compiler.compile(script, driverLoader))
                .isInstanceOf(ScriptCompilationException.class)
                .hasMessageContaining(script.toString());
    }

    @Test
    void exceptionThrownByScriptIsReported() throws IOException {
        Path script = script("throw new IllegalStateException('the script refused to run')");

        assertThatThrownBy(() -> compiler.compile(script, driverLoader))
                .isInstanceOf(ScriptCompilationException.class)
                .hasMessageContaining("the script refused to run")
                .hasMessageContaining(script.toString());
    }

    private Path script(String content) throws IOException {
        return Files.writeString(directory.resolve("dialect.groovy"), content);
    }
}

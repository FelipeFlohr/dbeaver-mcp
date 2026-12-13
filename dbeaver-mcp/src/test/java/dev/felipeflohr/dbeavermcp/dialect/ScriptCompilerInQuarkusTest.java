package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.driver.ChildFirstClassLoader;
import dev.felipeflohr.dbeavermcp.testsupport.FakeDriverSources;
import dev.felipeflohr.dbeavermcp.testsupport.TestJars;
import dev.felipeflohr.dbpeek.api.Dialect;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ScriptCompilerInQuarkusTest {

    @TempDir
    private Path directory;

    @Test
    void groovyDialectCompilesInsideTheQuarkusClassLoader() throws Exception {
        Path jar = TestJars.build(directory, "fake.jar", FakeDriverSources.driverAndValue());
        Path script = Files.writeString(directory.resolve("dialect.groovy"), """
                import com.example.fake.FakeValue
                import dev.felipeflohr.dbpeek.api.Dialect

                new Dialect() {
                    String driverClassName() { FakeValue.name }
                }
                """);

        try (ChildFirstClassLoader driverLoader = new ChildFirstClassLoader("driver:test/fake", List.of(jar), Dialect.class.getClassLoader())) {
            Dialect dialect = new ScriptCompiler().compile(script, driverLoader);

            assertThat(dialect.driverClassName()).isEqualTo(FakeDriverSources.VALUE_CLASS);
            assertThat(Dialect.class.getClassLoader().getClass().getName()).contains("Quarkus");
        }
    }
}

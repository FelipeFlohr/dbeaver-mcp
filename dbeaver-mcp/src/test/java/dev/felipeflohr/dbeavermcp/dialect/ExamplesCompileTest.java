package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.driver.ChildFirstClassLoader;
import dev.felipeflohr.dbeavermcp.testsupport.Examples;
import dev.felipeflohr.dbeavermcp.testsupport.TestDrivers;
import dev.felipeflohr.dbpeek.api.Dialect;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExamplesCompileTest {

    private static final Map<String, Path> DRIVERS = Map.of(
            "mysql", TestDrivers.mysql(),
            "sqlite", TestDrivers.sqlite()
    );

    private final ScriptCompiler compiler = new ScriptCompiler();

    @Test
    void everyExampleCompilesAgainstItsDriver() throws ScriptCompilationException {
        assertThat(Examples.databases()).containsExactlyInAnyOrderElementsOf(DRIVERS.keySet());

        for (String database : Examples.databases()) {
            assertThat(compile(database)).as(database).isInstanceOf(GenericDialectScript.class);
        }
    }

    @Test
    void sqliteExampleForcesOpenMode() throws ScriptCompilationException {
        assertThat(compile("sqlite").connectionProperties()).containsEntry("open_mode", "1");
    }

    @Test
    void mysqlExampleForbidsLockAndFileFunctions() throws ScriptCompilationException {
        assertThat(compile("mysql").forbiddenFunctions()).contains("get_lock", "release_lock", "release_all_locks", "load_file");
    }

    private Dialect compile(String database) throws ScriptCompilationException {
        ClassLoader driverLoader = new ChildFirstClassLoader("driver:example/" + database, List.of(DRIVERS.get(database)), getClass().getClassLoader());
        return compiler.compile(Examples.dialect(database), driverLoader);
    }
}

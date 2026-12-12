package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbpeek.api.Dialect;
import groovy.lang.GroovyClassLoader;
import groovy.lang.GroovyShell;
import org.codehaus.groovy.control.CompilerConfiguration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

public final class ScriptCompiler {

    public Dialect compile(Path script, ClassLoader driverLoader) throws ScriptCompilationException {
        Object result = evaluate(script, driverLoader);
        if (result instanceof Dialect dialect) {
            return dialect;
        }
        String type = result == null ? "null" : result.getClass().getName();
        throw new ScriptCompilationException(script, "script must return a Dialect, got " + type);
    }

    private static Object evaluate(Path script, ClassLoader driverLoader) throws ScriptCompilationException {
        GroovyShell shell = new GroovyShell(new GroovyClassLoader(driverLoader), new CompilerConfiguration());
        try {
            return shell.evaluate(script.toFile());
        } catch (IOException e) {
            throw new ScriptCompilationException(script, "could not read the script: " + e.getMessage(), e);
        } catch (RuntimeException | LinkageError e) {
            throw new ScriptCompilationException(script, Objects.requireNonNullElse(e.getMessage(), e.getClass().getName()), e);
        }
    }
}

package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases;
import dev.felipeflohr.dbeavermcp.database.OfficialDatabases.Official;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;
import dev.felipeflohr.dbpeek.api.Dialect;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@ApplicationScoped
public class DialectResolver {

    private static final Logger LOG = Logger.getLogger(DialectResolver.class);
    private static final String GENERIC_PROVIDER = "generic";
    private static final String SCRIPT = "dialect.groovy";

    private final ScriptCompiler compiler = new ScriptCompiler();
    private final Map<ScriptKey, CompiledScript> compiledScripts = new HashMap<>();

    public ResolvedDialect resolve(CatalogEntry entry, Optional<DatabaseFolder> folder, ResolvedDriver driver)
            throws NoDialectException, ScriptCompilationException {
        Optional<Dialect> official = OfficialDatabases.find(entry.provider(), entry.driver()).map(Official::dialect);
        Optional<Path> script = folder.flatMap(DatabaseFolder::script);
        if (script.isPresent()) {
            return new ResolvedDialect(compiled(script.get(), driver, official), DialectSource.SCRIPT);
        }
        return official
                .map(dialect -> new ResolvedDialect(dialect, DialectSource.OFFICIAL))
                .orElseThrow(() -> noDialect(entry));
    }

    private synchronized Dialect compiled(Path script, ResolvedDriver driver, Optional<Dialect> official)
            throws ScriptCompilationException {
        ScriptKey key = new ScriptKey(script, driver.classLoader(), driver.className());
        FileTime modified = lastModified(script);
        CompiledScript cached = compiledScripts.get(key);
        if (cached == null || !cached.modified().equals(modified)) {
            cached = compiledAt(modified, script, driver, official);
            compiledScripts.put(key, cached);
        }
        return cached.dialectOrFailure();
    }

    private CompiledScript compiledAt(FileTime modified, Path script, ResolvedDriver driver, Optional<Dialect> official) {
        try {
            return new CompiledScript(modified, compile(script, driver, official), null);
        } catch (ScriptCompilationException e) {
            return new CompiledScript(modified, null, e);
        }
    }

    private Dialect compile(Path script, ResolvedDriver driver, Optional<Dialect> official) throws ScriptCompilationException {
        Dialect dialect = compiler.compile(script, driver.classLoader());
        if (dialect instanceof GenericDialectScript genericScript) {
            genericScript.bind(new ScriptContext(driver.className(), official));
        }
        if (official.isPresent()) {
            LOG.warnf("%s replaces the official %s dialect", script, official.get().getClass().getSimpleName());
        }
        return dialect;
    }

    private static FileTime lastModified(Path script) throws ScriptCompilationException {
        try {
            return Files.getLastModifiedTime(script);
        } catch (IOException e) {
            throw new ScriptCompilationException(script, "could not read the script: " + e.getMessage(), e);
        }
    }

    private static NoDialectException noDialect(CatalogEntry entry) {
        String folder = GENERIC_PROVIDER.equals(entry.provider())
                ? entry.provider() + "/" + entry.driver()
                : entry.provider();
        return new NoDialectException("no dialect for " + entry.provider() + "/" + entry.driver()
                + "; create databases/" + folder + "/" + SCRIPT);
    }

    private record ScriptKey(
            Path script,
            ClassLoader classLoader,
            String driverClassName
    ) {}

    private record CompiledScript(
            FileTime modified,
            @Nullable Dialect dialect,
            @Nullable ScriptCompilationException failure
    ) {

        Dialect dialectOrFailure() throws ScriptCompilationException {
            if (failure != null) {
                throw failure;
            }
            return Objects.requireNonNull(dialect);
        }
    }
}

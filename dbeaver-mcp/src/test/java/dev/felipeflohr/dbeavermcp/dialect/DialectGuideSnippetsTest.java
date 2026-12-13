package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.driver.ChildFirstClassLoader;
import dev.felipeflohr.dbeavermcp.testsupport.DialectGuide;
import dev.felipeflohr.dbeavermcp.testsupport.TestDrivers;
import dev.felipeflohr.dbeavermcp.url.TunnelUrlHook;
import dev.felipeflohr.dbpeek.api.Dialect;
import groovy.lang.GroovyObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DialectGuideSnippetsTest {

    private static final String FRAGMENT_HEADER = """
            import com.mysql.cj.jdbc.JdbcConnection
            import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
            import dev.felipeflohr.dbpeek.api.Column
            import dev.felipeflohr.dbpeek.api.ErrorKind

            import java.sql.Connection
            import java.sql.SQLException
            import java.time.LocalDate

            class GuideSnippet extends GenericDialectScript {
            """;
    private static final String FRAGMENT_FOOTER = """
            }

            new GuideSnippet()
            """;
    private static final String FULL_SCRIPT_MARKER = "extends GenericDialectScript";
    private static final Set<String> GROOVY_OBJECT_METHODS = Arrays.stream(GroovyObject.class.getMethods())
            .map(Method::getName)
            .collect(Collectors.toSet());

    @TempDir
    Path scripts;

    private final ScriptCompiler compiler = new ScriptCompiler();

    @Test
    void everySnippetCompilesAndOnlyOverridesDialectMethods() throws IOException, ScriptCompilationException {
        List<Dialect> dialects = compileGuide();

        assertThat(dialects).isNotEmpty();
        for (Dialect dialect : dialects) {
            for (Method method : publicMethodsDeclaredBy(dialect.getClass())) {
                assertThat(overridesDialectMethod(method)).as(method.toString()).isTrue();
            }
        }
    }

    @Test
    void tunnelUrlSnippetNeverReturnsAnUrlThatBypassesTheTunnel() throws IOException, ScriptCompilationException {
        TunnelUrlHook hook = tunnelUrlSnippet();

        assertThat(hook.tunnelUrl("jdbc:custom:cluster=prod", "127.0.0.1", 40000)).isEmpty();
        assertThat(hook.tunnelUrl("jdbc:vendor://db.internal:5000/shop", "127.0.0.1", 40000))
                .contains("jdbc:vendor://127.0.0.1:40000/shop");
    }

    private TunnelUrlHook tunnelUrlSnippet() throws IOException, ScriptCompilationException {
        for (Dialect dialect : compileGuide()) {
            if (declares(dialect.getClass(), "tunnelUrl")) {
                return (TunnelUrlHook) dialect;
            }
        }
        throw new AssertionError("the guide has no tunnelUrl snippet");
    }

    private List<Dialect> compileGuide() throws IOException, ScriptCompilationException {
        List<String> blocks = DialectGuide.groovyBlocks();
        List<Dialect> dialects = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            dialects.add(compile(i, blocks.get(i)));
        }
        return dialects;
    }

    private Dialect compile(int index, String block) throws IOException, ScriptCompilationException {
        String script = block.contains(FULL_SCRIPT_MARKER) ? block : FRAGMENT_HEADER + block + FRAGMENT_FOOTER;
        Path file = Files.writeString(scripts.resolve("snippet" + index + ".groovy"), script);
        ClassLoader driverLoader = new ChildFirstClassLoader("driver:guide/" + index, List.of(TestDrivers.mysql()), getClass().getClassLoader());
        return compiler.compile(file, driverLoader);
    }

    private static List<Method> publicMethodsDeclaredBy(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isSynthetic())
                .filter(method -> !GROOVY_OBJECT_METHODS.contains(method.getName()))
                .toList();
    }

    private static boolean overridesDialectMethod(Method method) {
        try {
            GenericDialectScript.class.getMethod(method.getName(), method.getParameterTypes());
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    private static boolean declares(Class<?> type, String methodName) {
        return publicMethodsDeclaredBy(type).stream().anyMatch(method -> method.getName().equals(methodName));
    }
}

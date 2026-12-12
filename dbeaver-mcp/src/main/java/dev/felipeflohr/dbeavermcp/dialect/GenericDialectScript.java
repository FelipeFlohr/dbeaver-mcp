package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.url.TunnelUrlHook;
import dev.felipeflohr.dbpeek.api.Dialect;

import java.util.Optional;

public abstract class GenericDialectScript implements Dialect, TunnelUrlHook {

    private volatile ScriptContext context;

    @Override
    public final String driverClassName() {
        return boundContext().driverClassName();
    }

    @Override
    public Optional<String> tunnelUrl(String originalUrl, String localHost, int localPort) {
        return Optional.empty();
    }

    protected final Optional<Dialect> official() {
        return boundContext().official();
    }

    final void bind(ScriptContext context) {
        this.context = context;
    }

    private ScriptContext boundContext() {
        ScriptContext bound = context;
        if (bound == null) {
            throw new IllegalStateException(getClass().getName() + " is used before dbeaver-mcp bound it to a driver");
        }
        return bound;
    }
}

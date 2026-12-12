package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbpeek.api.Dialect;

import java.util.Optional;

public abstract class GenericDialectScript implements Dialect {

    private volatile ScriptContext context;

    @Override
    public final String driverClassName() {
        return boundContext().driverClassName();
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

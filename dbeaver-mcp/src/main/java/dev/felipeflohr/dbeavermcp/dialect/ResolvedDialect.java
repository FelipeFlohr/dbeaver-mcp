package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbeavermcp.url.TunnelUrlHook;
import dev.felipeflohr.dbpeek.api.Dialect;

public record ResolvedDialect(
        Dialect dialect,
        DialectSource source
) {

    public TunnelUrlHook tunnelUrlHook() {
        return dialect instanceof TunnelUrlHook hook ? hook : TunnelUrlHook.NONE;
    }
}

package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbpeek.api.Dialect;

public record ResolvedDialect(
        Dialect dialect,
        DialectSource source
) {}

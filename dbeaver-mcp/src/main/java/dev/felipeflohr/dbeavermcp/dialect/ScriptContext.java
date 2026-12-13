package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbpeek.api.Dialect;

import java.util.Optional;

record ScriptContext(
        String driverClassName,
        Optional<Dialect> official
) {}

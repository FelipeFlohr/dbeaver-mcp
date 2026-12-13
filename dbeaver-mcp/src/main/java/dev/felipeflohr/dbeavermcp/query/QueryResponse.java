package dev.felipeflohr.dbeavermcp.query;

import java.util.List;

public record QueryResponse(
        List<StatementResult> results
) {}

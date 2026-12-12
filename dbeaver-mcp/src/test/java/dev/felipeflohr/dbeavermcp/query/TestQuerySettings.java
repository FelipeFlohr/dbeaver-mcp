package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.config.McpSettings;

record TestQuerySettings(
        int defaultMaxRows,
        int maxRowsCeiling,
        int defaultTimeoutSeconds,
        int maxStatements
) implements McpSettings.Query {

    static TestQuerySettings defaults() {
        return new TestQuerySettings(200, 5000, 30, 50);
    }
}

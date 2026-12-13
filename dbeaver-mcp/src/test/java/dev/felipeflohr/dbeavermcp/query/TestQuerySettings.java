package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.config.McpSettings;

record TestQuerySettings(
        int defaultMaxRows,
        int maxRowsCeiling,
        int timeoutSeconds,
        int maxStatements,
        int maxValueLength
) implements McpSettings.Query {

    static TestQuerySettings defaults() {
        return new TestQuerySettings(200, 5000, 30, 50, 65_536);
    }

    TestQuerySettings withTimeoutSeconds(int seconds) {
        return new TestQuerySettings(defaultMaxRows, maxRowsCeiling, seconds, maxStatements, maxValueLength);
    }

    TestQuerySettings withMaxValueLength(int length) {
        return new TestQuerySettings(defaultMaxRows, maxRowsCeiling, timeoutSeconds, maxStatements, length);
    }
}

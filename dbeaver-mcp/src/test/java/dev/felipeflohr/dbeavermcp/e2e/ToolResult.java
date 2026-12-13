package dev.felipeflohr.dbeavermcp.e2e;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public record ToolResult(
        boolean error,
        String text
) {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String ROWS_START = "\"rows\":[[";
    private static final String ROWS_END = "]],\"truncated\"";

    public JsonNode json() {
        return JSON.readTree(text);
    }

    public JsonNode result(int index) {
        return json().path("results").path(index);
    }

    public String errorKind(int index) {
        return result(index).path("error").path("kind").asString();
    }

    public String firstRowsJson() {
        int start = text.indexOf(ROWS_START);
        int end = text.indexOf(ROWS_END, start);
        if (start < 0 || end < 0) {
            throw new AssertionError("No rows in " + text);
        }
        return text.substring(start + ROWS_START.length(), end);
    }
}

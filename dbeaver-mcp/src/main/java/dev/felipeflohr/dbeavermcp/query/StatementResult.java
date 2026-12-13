package dev.felipeflohr.dbeavermcp.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import org.jspecify.annotations.Nullable;

import java.util.List;

public sealed interface StatementResult permits StatementResult.Rows, StatementResult.Failure {

    @JsonPropertyOrder({
            "columns",
            "rows",
            "truncated",
            "rowLimit",
            "truncatedValues"
    })
    record Rows(
            List<String> columns,
            List<List<@Nullable Object>> rows,
            boolean truncated,
            int rowLimit,
            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer truncatedValues
    ) implements StatementResult {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({
            "kind",
            "message",
            "rejectedBy"
    })
    record Failure(
            String kind,
            String message,
            @Nullable String rejectedBy
    ) implements StatementResult {}
}

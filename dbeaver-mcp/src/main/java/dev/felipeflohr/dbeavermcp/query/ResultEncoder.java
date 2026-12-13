package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.query.StatementResult.Failure;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Rows;
import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

@ApplicationScoped
public class ResultEncoder {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();

    public String encode(QueryResponse response) {
        List<Object> results = response.results().stream().map(ResultEncoder::encoded).toList();
        return JSON.writeValueAsString(new EncodedResponse(results));
    }

    private static Object encoded(StatementResult result) {
        return switch (result) {
            case Rows rows -> rows;
            case Failure failure -> new EncodedFailure(failure);
        };
    }

    private record EncodedResponse(
            List<Object> results
    ) {}

    private record EncodedFailure(
            Failure error
    ) {}
}

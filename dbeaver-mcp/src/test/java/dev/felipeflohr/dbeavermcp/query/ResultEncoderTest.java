package dev.felipeflohr.dbeavermcp.query;

import dev.felipeflohr.dbeavermcp.query.StatementResult.Failure;
import dev.felipeflohr.dbeavermcp.query.StatementResult.Rows;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResultEncoderTest {

    private final ResultEncoder encoder = new ResultEncoder();

    @Test
    void encodesRowsAndErrorsInTheDocumentedShape() {
        QueryResponse response = new QueryResponse(List.of(
                new Rows(List.of("id", "name"), List.of(List.of(1, "a")), false, 200, null),
                new Failure("REJECTED", "multiple statements", "LEXICAL"),
                new Failure("TIMEOUT", "canceled", null)
        ));

        assertThat(encoder.encode(response)).isEqualTo("{\"results\":["
                + "{\"columns\":[\"id\",\"name\"],\"rows\":[[1,\"a\"]],\"truncated\":false,\"rowLimit\":200},"
                + "{\"error\":{\"kind\":\"REJECTED\",\"message\":\"multiple statements\",\"rejectedBy\":\"LEXICAL\"}},"
                + "{\"error\":{\"kind\":\"TIMEOUT\",\"message\":\"canceled\"}}]}");
    }

    @Test
    void reportsHowManyValuesWereCutAfterTheRowLimit() {
        QueryResponse response = new QueryResponse(List.of(new Rows(List.of("v"), List.of(List.of("abc")), false, 200, 3)));

        assertThat(encoder.encode(response))
                .isEqualTo("{\"results\":[{\"columns\":[\"v\"],\"rows\":[[\"abc\"]],\"truncated\":false,\"rowLimit\":200,\"truncatedValues\":3}]}");
    }

    @Test
    void encodesTemporalValuesAsIso8601() {
        assertThat(encodedValues(
                LocalDate.of(2024, 7, 2),
                LocalTime.of(13, 45, 30),
                LocalDateTime.of(2024, 7, 2, 13, 45, 30),
                OffsetDateTime.of(2024, 7, 2, 13, 45, 30, 0, ZoneOffset.UTC)
        )).isEqualTo("[\"2024-07-02\",\"13:45:30\",\"2024-07-02T13:45:30\",\"2024-07-02T13:45:30Z\"]");
    }

    @Test
    void encodesBigDecimalWithoutScientificNotation() {
        assertThat(encodedValues(new BigDecimal("1E+3"), new BigDecimal("0.000001"))).isEqualTo("[1000,0.000001]");
    }

    @Test
    void encodesBytesAsBase64() {
        assertThat(encodedValues((Object) new byte[] {1, 2, 3})).isEqualTo("[\"AQID\"]");
    }

    @Test
    void keepsNullsInsideRows() {
        assertThat(encodedValues("a", null, true)).isEqualTo("[\"a\",null,true]");
    }

    private String encodedValues(Object... values) {
        String encoded = encoder.encode(new QueryResponse(List.of(new Rows(List.of("v"), List.of(Arrays.asList(values)), false, 1, null))));
        return encoded.substring(encoded.indexOf("\"rows\":[") + "\"rows\":[".length(), encoded.indexOf("],\"truncated\""));
    }
}

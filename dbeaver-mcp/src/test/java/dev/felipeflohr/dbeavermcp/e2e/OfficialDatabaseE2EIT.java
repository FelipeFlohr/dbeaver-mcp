package dev.felipeflohr.dbeavermcp.e2e;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class OfficialDatabaseE2EIT {

    private static final String COUNT_ITEMS = "SELECT COUNT(*) FROM e2e_items";

    protected E2ESupport support;

    protected abstract E2EDatabase database();

    @BeforeAll
    void start() {
        support = E2ESupport.start(database());
    }

    @AfterAll
    void stop() {
        if (support != null) {
            support.close();
        }
    }

    @Test
    void listsTheConnectionAsAvailableAndOfficial() {
        JsonNode connection = support.listConnections().json().path("connections").path(0);

        assertThat(connection.path("connectionName").asString()).isEqualTo(E2ESupport.CONNECTION_NAME);
        assertThat(connection.path("available").asBoolean()).isTrue();
        assertThat(connection.path("dialect").asString()).isEqualTo("OFFICIAL");
        assertThat(connection.path("driverSource").asString()).isEqualTo("EMBEDDED");
    }

    @Test
    void selectReturnsRowsInTheCompactShape() {
        ToolResult result = support.query(List.of("SELECT id, name FROM e2e_items WHERE id = 1"));

        assertThat(result.error()).isFalse();
        assertThat(result.text().toLowerCase(Locale.ROOT))
                .isEqualTo("{\"results\":[{\"columns\":[\"id\",\"name\"],\"rows\":[[1,\"item 1\"]],\"truncated\":false,\"rowlimit\":200}]}");
    }

    @Test
    void everyVendorTypeIsSerialized() {
        assertSoftly(softly -> database().typeCases().forEach(typeCase -> softly.assertThat(support.query(List.of(typeCase.sql())).firstRowsJson())
                .as(typeCase.description())
                .isEqualTo(typeCase.expectedJson())));
    }

    @Test
    void writeAttemptsAreRejectedAndDataIsUntouched() {
        long before = support.count(COUNT_ITEMS);

        ToolResult result = support.query(List.of(
                "INSERT INTO e2e_items (id, name) VALUES (100, 'intruder')",
                "COMMIT; DROP TABLE e2e_items",
                "DELETE FROM e2e_items"
        ));

        assertThat(List.of(result.errorKind(0), result.errorKind(1), result.errorKind(2))).containsOnly("REJECTED");
        assertThat(support.count(COUNT_ITEMS)).isEqualTo(before).isEqualTo(E2ESupport.ITEM_COUNT);
    }

    @Test
    void multipleStatementsWithOneFailing() {
        ToolResult result = support.query(List.of(COUNT_ITEMS, "SELECT * FROM e2e_missing", COUNT_ITEMS));

        assertThat(result.error()).isFalse();
        assertThat(result.result(0).path("rows").path(0).path(0).asInt()).isEqualTo(E2ESupport.ITEM_COUNT);
        assertThat(result.result(1).has("error")).isTrue();
        assertThat(result.result(2).path("rows").path(0).path(0).asInt()).isEqualTo(E2ESupport.ITEM_COUNT);
    }

    @Test
    void unknownTableIsClassified() {
        assertThat(support.query(List.of("SELECT * FROM e2e_missing")).errorKind(0)).isEqualTo("UNKNOWN_IDENTIFIER");
    }

    @Test
    void slowQueryTimesOut() {
        ToolResult result = support.query(List.of(database().slowQuery()), 1, null);

        assertThat(result.errorKind(0)).isEqualTo("TIMEOUT");
        assertThat(support.query(List.of(COUNT_ITEMS)).result(0).path("rows").path(0).path(0).asInt()).isEqualTo(E2ESupport.ITEM_COUNT);
    }

    @Test
    void statementsAfterTheTimeLimitAreNotRun() {
        ToolResult result = support.query(List.of(database().slowQuery(), COUNT_ITEMS), 1, null);

        assertThat(result.errorKind(0)).isEqualTo("TIMEOUT");
        assertThat(result.errorKind(1)).isEqualTo("TIMEOUT");
        assertThat(result.result(1).path("error").path("message").asString()).contains("Not run");
    }

    @Test
    void limitAndTruncation() {
        JsonNode rows = support.query(List.of("SELECT id FROM e2e_items ORDER BY id"), null, 10).result(0);

        assertThat(rows.path("rows").size()).isEqualTo(10);
        assertThat(rows.path("truncated").asBoolean()).isTrue();
        assertThat(rows.path("rowLimit").asInt()).isEqualTo(10);
    }
}

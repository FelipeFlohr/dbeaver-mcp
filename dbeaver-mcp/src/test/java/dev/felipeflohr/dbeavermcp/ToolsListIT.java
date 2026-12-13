package dev.felipeflohr.dbeavermcp;

import io.quarkiverse.mcp.server.test.McpAssured;
import io.quarkiverse.mcp.server.test.McpAssured.McpStdioTestClient;
import io.quarkiverse.mcp.server.test.McpAssured.ToolAnnotations;
import io.quarkiverse.mcp.server.test.McpAssured.ToolInfo;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolsListIT {

    @Test
    void exposesExactlyTheTwoTools() {
        try (McpStdioTestClient client = McpAssured.newConnectedStdioClient()) {
            client.when()
                    .toolsList(page -> {
                        assertThat(page.size()).isEqualTo(2);
                        assertThat(page.findByName("list_available_connections")).isNotNull();
                        assertThat(page.findByName("execute_read_only_query")).isNotNull();
                    })
                    .thenAssertResults();
        }
    }

    @Test
    void announcesBothToolsAsReadOnlyAndNonDestructive() {
        try (McpStdioTestClient client = McpAssured.newConnectedStdioClient()) {
            client.when()
                    .toolsList(page -> {
                        assertReadOnly(page.findByName("list_available_connections"), false);
                        assertReadOnly(page.findByName("execute_read_only_query"), true);
                    })
                    .thenAssertResults();
        }
    }

    private static void assertReadOnly(ToolInfo tool, boolean reachesDatabases) {
        assertThat(tool.annotations()).isPresent();
        ToolAnnotations annotations = tool.annotations().get();
        assertThat(annotations.title()).isNotBlank();
        assertThat(annotations.readOnlyHint()).isTrue();
        assertThat(annotations.destructiveHint()).isFalse();
        assertThat(annotations.idempotentHint()).isTrue();
        assertThat(annotations.openWorldHint()).isEqualTo(reachesDatabases);
    }
}

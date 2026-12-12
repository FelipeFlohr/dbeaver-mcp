package dev.felipeflohr.dbeavermcp;

import io.quarkiverse.mcp.server.test.McpAssured;
import io.quarkiverse.mcp.server.test.McpAssured.McpStdioTestClient;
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
}

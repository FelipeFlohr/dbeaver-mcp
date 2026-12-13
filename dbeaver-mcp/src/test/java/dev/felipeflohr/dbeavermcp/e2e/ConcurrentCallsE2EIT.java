package dev.felipeflohr.dbeavermcp.e2e;

import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrentCallsE2EIT {

    private static final int CALLS = 8;
    private static final String ONE_SECOND_QUERY = "SELECT pg_sleep(1)";

    @Test
    void callsBeyondTheWorkerPoolRunAtTheSameTime() throws Exception {
        try (PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres").withTag("latest"))) {
            container.start();
            Map<String, String> environment = new HashMap<>(E2ESupport.layoutFor(new PostgresE2EDatabase("latest"), container).environment());
            environment.put("QUARKUS_THREAD_POOL_MAX_THREADS", "2");
            try (StdioMcpClient client = StdioMcpClient.start(environment)) {
                long start = System.nanoTime();
                List<CompletableFuture<JsonNode>> calls = IntStream.range(0, CALLS)
                        .mapToObj(call -> client.callTool("execute_read_only_query", Map.of(
                                "connectionName", E2ESupport.CONNECTION_NAME,
                                "statements", List.of(ONE_SECOND_QUERY)
                        )))
                        .toList();
                List<JsonNode> responses = calls.stream().map(CompletableFuture::join).toList();

                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
                assertThat(responses).allSatisfy(response -> assertThat(response.path("result").path("isError").asBoolean(true)).isFalse());
            }
        }
    }
}

package dev.felipeflohr.dbeavermcp.e2e;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class StdioMcpClient implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path SERVER_JAR = Path.of("target", "quarkus-app", "quarkus-run.jar");

    private final Process process;
    private final BufferedWriter input;
    private final Map<Long, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final Thread reader;

    private StdioMcpClient(Process process) {
        this.process = process;
        this.input = process.outputWriter(StandardCharsets.UTF_8);
        this.reader = Thread.ofPlatform().daemon().start(this::readResponses);
    }

    public static StdioMcpClient start(Map<String, String> environment) throws IOException {
        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder builder = new ProcessBuilder(java, "-jar", SERVER_JAR.toAbsolutePath().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().putAll(environment);
        StdioMcpClient client = new StdioMcpClient(builder.start());
        client.initialize();
        return client;
    }

    public CompletableFuture<JsonNode> callTool(String tool, Map<String, Object> arguments) {
        return request("tools/call", Map.of("name", tool, "arguments", arguments));
    }

    @Override
    public void close() throws IOException, InterruptedException {
        input.close();
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.destroyForcibly();
        }
        reader.join(Duration.ofSeconds(5));
    }

    private void initialize() {
        request("initialize", Map.of(
                "protocolVersion", "2025-06-18",
                "capabilities", Map.of(),
                "clientInfo", Map.of("name", "benchmark", "version", "1")
        )).join();
        send(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
    }

    private CompletableFuture<JsonNode> request(String method, Map<String, Object> params) {
        long id = ids.incrementAndGet();
        CompletableFuture<JsonNode> response = new CompletableFuture<>();
        pending.put(id, response);
        send(Map.of("jsonrpc", "2.0", "id", id, "method", method, "params", params));
        return response;
    }

    private synchronized void send(Map<String, Object> message) {
        try {
            input.write(JSON.writeValueAsString(message));
            input.newLine();
            input.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void readResponses() {
        try (BufferedReader output = process.inputReader(StandardCharsets.UTF_8)) {
            String line;
            while ((line = output.readLine()) != null) {
                complete(line);
            }
            pending.values().forEach(response -> response.completeExceptionally(new IOException("Server closed its output")));
        } catch (IOException e) {
            pending.values().forEach(response -> response.completeExceptionally(e));
        }
    }

    private void complete(String line) {
        try {
            JsonNode message = JSON.readTree(line);
            CompletableFuture<JsonNode> response = pending.remove(message.path("id").asLong(-1));
            if (response != null) {
                response.complete(message);
            }
        } catch (JacksonException ignored) {
        }
    }
}

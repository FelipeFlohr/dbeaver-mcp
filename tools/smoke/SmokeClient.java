import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class SmokeClient {

    private static final String OFFICIAL_CONNECTION = "smoke-postgres";
    private static final String COMMUNITY_CONNECTION = "smoke-generic";
    private static final String COMMUNITY_DRIVER = "pg-community";
    private static final List<String> STATEMENTS = List.of("SELECT 1 AS one", "DELETE FROM pg_class");
    private static final long RESPONSE_TIMEOUT_SECONDS = 120;
    private static final long EXIT_TIMEOUT_SECONDS = 10;
    private static final List<String> CLIENT_ENVIRONMENT = List.of(
            "APPDATA", "HOMEDRIVE", "HOMEPATH", "LOCALAPPDATA", "PROCESSOR_ARCHITECTURE", "PROGRAMFILES", "SYSTEMDRIVE", "SYSTEMROOT",
            "TEMP", "USERNAME", "USERPROFILE", "HOME", "LOGNAME", "SHELL", "TERM", "USER");

    public static void main(String[] arguments) throws Exception {
        Options options = Options.parse(arguments);
        Path work = Files.createTempDirectory("dbeaver-mcp-smoke-");
        try {
            new SmokeClient().run(options, work);
            System.out.println("SMOKE OK");
        } catch (SmokeFailure failure) {
            System.out.println("SMOKE FAILED: " + failure.getMessage());
            System.out.println("server log: " + work.resolve("stderr.log"));
            System.exit(1);
        }
    }

    private void run(Options options, Path work) throws Exception {
        Path workspace = work.resolve("workspace");
        Path dbeaver = work.resolve("dbeaver");
        new FakeDbeaver(options, workspace, dbeaver).write();
        options.communityJar().ifPresent(jar -> CommunityFolders.install(options.install(), jar));

        try (McpProcess server = McpProcess.start(options.install(), List.of("--dbeavermcp.dbeaver.workspace-dir=" + workspace), environment(dbeaver), work.resolve("stderr.log"))) {
            Object initialized = server.request("initialize", Json.object(
                    "protocolVersion", "2025-06-18",
                    "capabilities", Json.object(),
                    "clientInfo", Json.object("name", "dbeaver-mcp-smoke", "version", "1")));
            Object version = Json.at(Json.at(initialized, "serverInfo"), "version");
            check(options.version().equals(version), "the server reports version " + version + ", expected " + options.version());
            server.notify("notifications/initialized");

            List<Object> tools = Json.list(Json.at(server.request("tools/list", Json.object()), "tools"));
            check(tools.size() == 2, "expected 2 tools, got " + tools.size());

            Map<String, Object> listing = toolResult(server.request("tools/call", Json.object(
                    "name", "list_available_connections",
                    "arguments", Json.object())));
            String officialDriverSource = options.communityJar().isPresent() ? "OVERRIDE" : "EMBEDDED";
            checkQueries(server, availableConnection(listing, OFFICIAL_CONNECTION, "driverSource", officialDriverSource));
            if (options.communityJar().isPresent()) {
                checkQueries(server, availableConnection(listing, COMMUNITY_CONNECTION, "dialect", "SCRIPT"));
            }
            server.closeInput();
            check(server.exitsWithin(EXIT_TIMEOUT_SECONDS), "the server did not exit within " + EXIT_TIMEOUT_SECONDS + " s after stdin closed");
        }
    }

    private static String availableConnection(Map<String, Object> listing, String name, String field, String expected) {
        Map<String, Object> connection = Json.list(listing.get("connections")).stream()
                .map(Json::map)
                .filter(candidate -> name.equals(candidate.get("name")))
                .findFirst()
                .orElseThrow(() -> new SmokeFailure("connection " + name + " is not listed: " + listing));
        check(Boolean.TRUE.equals(connection.get("available")), "connection " + name + " is not available: " + connection);
        check(expected.equals(connection.get(field)), "connection " + name + " has " + field + " " + connection.get(field) + ", expected " + expected);
        return (String) connection.get("connectionName");
    }

    private static void checkQueries(McpProcess server, String connectionName) throws Exception {
        Map<String, Object> result = toolResult(server.request("tools/call", Json.object(
                "name", "execute_read_only_query",
                "arguments", Json.object("connectionName", connectionName, "statements", STATEMENTS))));
        List<Object> results = Json.list(result.get("results"));
        Object firstValue = Json.list(Json.list(Json.at(results.get(0), "rows")).get(0)).get(0);
        check(firstValue instanceof Number number && number.intValue() == 1, connectionName + ": SELECT 1 returned " + results.get(0));
        Object kind = Json.at(Json.at(results.get(1), "error"), "kind");
        check("REJECTED".equals(kind), connectionName + ": DELETE was not rejected: " + results.get(1));
    }

    private static Map<String, Object> toolResult(Object response) {
        Map<String, Object> result = Json.map(response);
        Map<String, Object> content = Json.map(Json.list(result.get("content")).get(0));
        return Json.map(Json.parse((String) content.get("text")));
    }

    private static Map<String, String> environment(Path dbeaver) {
        Map<String, String> environment = new LinkedHashMap<>();
        for (String inherited : CLIENT_ENVIRONMENT) {
            Optional.ofNullable(System.getenv(inherited)).ifPresent(value -> environment.put(inherited, value));
        }
        environment.put("DBEAVERMCP_DBEAVER_HOME", dbeaver.resolve("home").toString());
        environment.put("DBEAVERMCP_DBEAVER_DRIVERS_FILE", dbeaver.resolve("drivers.xml").toString());
        environment.put("DBEAVERMCP_DBEAVER_DRIVERS_HOME", dbeaver.resolve("drivers").toString());
        return environment;
    }

    static void check(boolean condition, String failure) {
        if (!condition) {
            throw new SmokeFailure(failure);
        }
    }

    static final class SmokeFailure extends RuntimeException {

        SmokeFailure(String message) {
            super(message);
        }
    }

    record Options(
            Path install,
            String version,
            String pgHost,
            int pgPort,
            String pgUser,
            String pgPassword,
            String pgDatabase,
            Optional<Path> communityJar
    ) {

        static Options parse(String[] arguments) {
            Map<String, String> values = new LinkedHashMap<>();
            for (int index = 0; index + 1 < arguments.length; index += 2) {
                values.put(arguments[index], arguments[index + 1]);
            }
            return new Options(
                    Path.of(required(values, "--install")).toAbsolutePath(),
                    required(values, "--version"),
                    required(values, "--pg-host"),
                    Integer.parseInt(required(values, "--pg-port")),
                    required(values, "--pg-user"),
                    required(values, "--pg-password"),
                    required(values, "--pg-database"),
                    Optional.ofNullable(values.get("--community-jar")).map(Path::of).map(Path::toAbsolutePath));
        }

        private static String required(Map<String, String> values, String name) {
            String value = values.get(name);
            if (value == null) {
                throw new IllegalArgumentException("missing " + name + "; usage: java SmokeClient.java --install <dir> --version <version> --pg-host <host> "
                        + "--pg-port <port> --pg-user <user> --pg-password <password> --pg-database <db> [--community-jar <jar>]");
            }
            return value;
        }
    }

    record FakeDbeaver(
            Options options,
            Path workspace,
            Path dbeaver
    ) {

        private static final String CIPHER_KEY = "babb4a9f774ab853c96c2d653dfe544a";
        private static final String CIPHER_IV = "00000000000000000000000000000000";
        private static final int RANDOM_PREFIX_LENGTH = 16;

        void write() throws IOException, GeneralSecurityException {
            Path dbeaverFolder = Files.createDirectories(workspace.resolve("General").resolve(".dbeaver"));
            Map<String, Object> connections = new LinkedHashMap<>();
            Map<String, Object> credentials = new LinkedHashMap<>();
            connections.put("smoke-1", dataSource("postgresql", "postgres-jdbc", OFFICIAL_CONNECTION));
            credentials.put("smoke-1", secret());
            if (options.communityJar().isPresent()) {
                connections.put("smoke-2", dataSource("generic", COMMUNITY_DRIVER, COMMUNITY_CONNECTION));
                credentials.put("smoke-2", secret());
            }
            Files.writeString(dbeaverFolder.resolve("data-sources.json"), Json.write(Json.object("connections", connections)));
            Files.write(dbeaverFolder.resolve("credentials-config.json"), encrypt(Json.write(credentials).getBytes(StandardCharsets.UTF_8)));
            Files.createDirectories(dbeaver.resolve("home"));
            Files.createDirectories(dbeaver.resolve("drivers"));
            Files.writeString(dbeaver.resolve("drivers.xml"), """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <drivers><provider id="generic"><driver id="%s" name="%s" class="org.postgresql.Driver" custom="true"/></provider></drivers>
                    """.formatted(COMMUNITY_DRIVER, COMMUNITY_DRIVER));
        }

        private Map<String, Object> dataSource(String provider, String driver, String name) {
            return Json.object(
                    "provider", provider,
                    "driver", driver,
                    "name", name,
                    "save-password", true,
                    "configuration", Json.object(
                            "url", "jdbc:postgresql://" + options.pgHost() + ":" + options.pgPort() + "/" + options.pgDatabase(),
                            "host", options.pgHost(),
                            "port", String.valueOf(options.pgPort()),
                            "database", options.pgDatabase(),
                            "configurationType", "MANUAL",
                            "properties", Json.object()));
        }

        private Map<String, Object> secret() {
            return Json.object("#connection", Json.object("user", options.pgUser(), "password", options.pgPassword()));
        }

        private static byte[] encrypt(byte[] json) throws GeneralSecurityException {
            byte[] plain = new byte[RANDOM_PREFIX_LENGTH + json.length];
            byte[] prefix = new byte[RANDOM_PREFIX_LENGTH];
            new SecureRandom().nextBytes(prefix);
            System.arraycopy(prefix, 0, plain, 0, RANDOM_PREFIX_LENGTH);
            System.arraycopy(json, 0, plain, RANDOM_PREFIX_LENGTH, json.length);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(HexFormat.of().parseHex(CIPHER_KEY), "AES"),
                    new IvParameterSpec(HexFormat.of().parseHex(CIPHER_IV)));
            return cipher.doFinal(plain);
        }
    }

    static final class CommunityFolders {

        private static final String SCRIPT = """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class SmokeDialect extends GenericDialectScript {
                }

                new SmokeDialect()
                """;

        private CommunityFolders() {
        }

        static void install(Path install, Path jar) {
            try {
                Path override = Files.createDirectories(install.resolve("databases").resolve("postgresql").resolve("postgres-jdbc"));
                Files.copy(jar, override.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                Path generic = Files.createDirectories(install.resolve("databases").resolve("generic").resolve(COMMUNITY_DRIVER));
                Files.copy(jar, generic.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                Files.writeString(generic.resolve("dialect.groovy"), SCRIPT);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    static final class McpProcess implements AutoCloseable {

        private final Process process;
        private final OutputStream input;
        private final BlockingQueue<Object> messages = new LinkedBlockingQueue<>();
        private int nextId = 1;

        private McpProcess(Process process) {
            this.process = process;
            this.input = process.getOutputStream();
            Thread reader = new Thread(this::readOutput, "smoke-stdout");
            reader.setDaemon(true);
            reader.start();
        }

        static McpProcess start(Path install, List<String> arguments, Map<String, String> environment, Path stderr) throws IOException {
            boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
            Path launcher = install.resolve("bin").resolve(windows ? "dbeaver-mcp.cmd" : "dbeaver-mcp");
            List<String> command = new ArrayList<>(List.of(launcher.toString()));
            command.addAll(arguments);
            ProcessBuilder builder = new ProcessBuilder(command)
                    .directory(Files.createTempDirectory("dbeaver-mcp-smoke-cwd-").toFile())
                    .redirectError(stderr.toFile());
            builder.environment().clear();
            builder.environment().putAll(environment);
            return new McpProcess(builder.start());
        }

        Object request(String method, Map<String, Object> params) throws IOException, InterruptedException {
            int id = nextId++;
            send(Json.object("jsonrpc", "2.0", "id", id, "method", method, "params", params));
            while (true) {
                Object message = messages.poll(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                check(message != null, "no response to " + method + " within " + RESPONSE_TIMEOUT_SECONDS + " s");
                if (message instanceof SmokeFailure failure) {
                    throw failure;
                }
                Map<String, Object> response = Json.map(message);
                if (response.containsKey("id") && ((Number) response.get("id")).intValue() == id) {
                    check(!response.containsKey("error"), method + " failed: " + response.get("error"));
                    return response.get("result");
                }
            }
        }

        void notify(String method) throws IOException {
            send(Json.object("jsonrpc", "2.0", "method", method));
        }

        void closeInput() throws IOException {
            input.close();
        }

        boolean exitsWithin(long seconds) throws InterruptedException {
            return process.waitFor(seconds, TimeUnit.SECONDS);
        }

        @Override
        public void close() {
            process.destroyForcibly();
        }

        private void send(Map<String, Object> message) throws IOException {
            input.write((Json.write(message) + "\n").getBytes(StandardCharsets.UTF_8));
            input.flush();
        }

        private void readOutput() {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    messages.add(jsonRpcMessage(line));
                }
            } catch (IOException e) {
                messages.add(new SmokeFailure("reading stdout failed: " + e.getMessage()));
            }
        }

        private static Object jsonRpcMessage(String line) {
            try {
                Map<String, Object> message = Json.map(Json.parse(line));
                return "2.0".equals(message.get("jsonrpc")) ? message : new SmokeFailure("stdout line is not JSON-RPC 2.0: " + line);
            } catch (RuntimeException e) {
                return new SmokeFailure("stdout line is not JSON: " + line);
            }
        }
    }

    static final class Json {

        private final String text;
        private int position;

        private Json(String text) {
            this.text = text;
        }

        static Object parse(String text) {
            Json json = new Json(text);
            Object value = json.value();
            json.skipWhitespace();
            if (json.position != text.length()) {
                throw new IllegalArgumentException("trailing characters at " + json.position);
            }
            return value;
        }

        static Map<String, Object> object(Object... keysAndValues) {
            Map<String, Object> object = new LinkedHashMap<>();
            for (int index = 0; index < keysAndValues.length; index += 2) {
                object.put((String) keysAndValues[index], keysAndValues[index + 1]);
            }
            return object;
        }

        @SuppressWarnings("unchecked")
        static Map<String, Object> map(Object value) {
            if (!(value instanceof Map)) {
                throw new SmokeFailure("expected a JSON object, got " + value);
            }
            return (Map<String, Object>) value;
        }

        @SuppressWarnings("unchecked")
        static List<Object> list(Object value) {
            if (!(value instanceof List)) {
                throw new SmokeFailure("expected a JSON array, got " + value);
            }
            return (List<Object>) value;
        }

        static Object at(Object value, String key) {
            return map(value).get(key);
        }

        static String write(Object value) {
            return switch (value) {
                case null -> "null";
                case String string -> quote(string);
                case Number number -> number.toString();
                case Boolean bool -> bool.toString();
                case Map<?, ?> map -> map.entrySet().stream()
                        .map(entry -> quote(String.valueOf(entry.getKey())) + ":" + write(entry.getValue()))
                        .collect(Collectors.joining(",", "{", "}"));
                case List<?> list -> list.stream().map(Json::write).collect(Collectors.joining(",", "[", "]"));
                default -> throw new IllegalArgumentException("cannot write " + value.getClass());
            };
        }

        private static String quote(String value) {
            StringBuilder quoted = new StringBuilder("\"");
            for (char character : value.toCharArray()) {
                switch (character) {
                    case '"' -> quoted.append("\\\"");
                    case '\\' -> quoted.append("\\\\");
                    case '\n' -> quoted.append("\\n");
                    case '\r' -> quoted.append("\\r");
                    case '\t' -> quoted.append("\\t");
                    default -> {
                        if (character < 0x20) {
                            quoted.append(String.format("\\u%04x", (int) character));
                        } else {
                            quoted.append(character);
                        }
                    }
                }
            }
            return quoted.append('"').toString();
        }

        private Object value() {
            skipWhitespace();
            char character = text.charAt(position);
            return switch (character) {
                case '{' -> objectValue();
                case '[' -> arrayValue();
                case '"' -> stringValue();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> numberValue();
            };
        }

        private Map<String, Object> objectValue() {
            Map<String, Object> object = new LinkedHashMap<>();
            position++;
            skipWhitespace();
            if (text.charAt(position) == '}') {
                position++;
                return object;
            }
            while (true) {
                skipWhitespace();
                String key = stringValue();
                skipWhitespace();
                expect(':');
                object.put(key, value());
                skipWhitespace();
                if (text.charAt(position++) == '}') {
                    return object;
                }
            }
        }

        private List<Object> arrayValue() {
            List<Object> array = new ArrayList<>();
            position++;
            skipWhitespace();
            if (text.charAt(position) == ']') {
                position++;
                return array;
            }
            while (true) {
                array.add(value());
                skipWhitespace();
                if (text.charAt(position++) == ']') {
                    return array;
                }
            }
        }

        private String stringValue() {
            expect('"');
            StringBuilder value = new StringBuilder();
            while (true) {
                char character = text.charAt(position++);
                if (character == '"') {
                    return value.toString();
                }
                if (character != '\\') {
                    value.append(character);
                    continue;
                }
                char escaped = text.charAt(position++);
                switch (escaped) {
                    case 'n' -> value.append('\n');
                    case 'r' -> value.append('\r');
                    case 't' -> value.append('\t');
                    case 'b' -> value.append('\b');
                    case 'f' -> value.append('\f');
                    case 'u' -> {
                        value.append((char) Integer.parseInt(text.substring(position, position + 4), 16));
                        position += 4;
                    }
                    default -> value.append(escaped);
                }
            }
        }

        private Object numberValue() {
            int start = position;
            while (position < text.length() && "+-0123456789.eE".indexOf(text.charAt(position)) >= 0) {
                position++;
            }
            String number = text.substring(start, position);
            if (number.isEmpty()) {
                throw new IllegalArgumentException("unexpected character at " + start);
            }
            return number.matches("-?\\d+") ? (Object) Long.parseLong(number) : (Object) Double.parseDouble(number);
        }

        private Object literal(String word, Object value) {
            if (!text.startsWith(word, position)) {
                throw new IllegalArgumentException("unexpected literal at " + position);
            }
            position += word.length();
            return value;
        }

        private void expect(char character) {
            if (text.charAt(position++) != character) {
                throw new IllegalArgumentException("expected " + character + " at " + (position - 1));
            }
        }

        private void skipWhitespace() {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
        }
    }
}

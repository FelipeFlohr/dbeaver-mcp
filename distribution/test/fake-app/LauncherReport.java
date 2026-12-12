import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class LauncherReport {

    public static void main(String[] arguments) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("install-dir=" + System.getProperty("dbeavermcp.install-dir"));
        for (String argument : arguments) {
            lines.add("argument=" + argument);
        }
        Files.write(Path.of(System.getenv("LAUNCHER_TEST_REPORT")), lines, StandardCharsets.UTF_8);
        System.err.println(String.join(System.lineSeparator(), lines));
    }
}

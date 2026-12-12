package dev.felipeflohr.dbeavermcp.testsupport;

import java.nio.file.Files;
import java.nio.file.Path;

public final class TestDrivers {

    public static final String MYSQL_DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";
    public static final String SQLITE_DRIVER_CLASS = "org.sqlite.JDBC";

    private static final Path DRIVERS = Path.of("target", "test-drivers").toAbsolutePath();

    private TestDrivers() {
    }

    public static Path mysql() {
        return jar("mysql-connector-j.jar");
    }

    public static Path sqlite() {
        return jar("sqlite-jdbc.jar");
    }

    private static Path jar(String name) {
        Path jar = DRIVERS.resolve(name);
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException(jar + " is missing; the maven-dependency-plugin copies it in process-test-resources");
        }
        return jar;
    }
}

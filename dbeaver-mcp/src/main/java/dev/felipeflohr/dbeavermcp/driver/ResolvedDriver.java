package dev.felipeflohr.dbeavermcp.driver;

import java.nio.file.Path;
import java.sql.Driver;
import java.util.List;

public record ResolvedDriver(
        Driver driver,
        String className,
        ClassLoader classLoader,
        DriverSource source,
        List<Path> jars
) {

    public ResolvedDriver {
        jars = List.copyOf(jars);
    }
}

package dev.felipeflohr.dbeavermcp.testsupport;

import java.util.Map;

public final class FakeDriverSources {

    public static final String DRIVER_CLASS = "com.example.fake.FakeDriver";
    public static final String VALUE_CLASS = "com.example.fake.FakeValue";

    private static final String DRIVER_TEMPLATE = """
            package %s;

            import java.sql.Connection;
            import java.sql.DriverPropertyInfo;
            import java.sql.SQLException;
            import java.sql.SQLFeatureNotSupportedException;
            import java.util.Properties;
            import java.util.logging.Logger;

            public class %s implements java.sql.Driver {
                public Connection connect(String url, Properties info) throws SQLException {
                    %s
                }
                public boolean acceptsURL(String url) { return url.startsWith("jdbc:fake:"); }
                public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) { return new DriverPropertyInfo[0]; }
                public int getMajorVersion() { return 1; }
                public int getMinorVersion() { return 0; }
                public boolean jdbcCompliant() { return false; }
                public Logger getParentLogger() throws SQLFeatureNotSupportedException { throw new SQLFeatureNotSupportedException(); }
            }
            """;

    private static final String REFUSED_CONNECT = "throw new SQLException(\"fake driver never connects\");";
    private static final String TRAPPED_CONNECT = "throw new IllegalStateException(\"connect must not be called\");";

    private static final String VALUE_SOURCE = """
            package com.example.fake;

            public class FakeValue {
                public String toString() { return "fake value"; }
            }
            """;

    private FakeDriverSources() {
    }

    public static Map<String, String> driverAndValue() {
        return Map.of(
                DRIVER_CLASS, driverSource(DRIVER_CLASS),
                VALUE_CLASS, VALUE_SOURCE
        );
    }

    public static Map<String, String> driver(String className) {
        return Map.of(className, driverSource(className));
    }

    public static String trappingDriver(String className) {
        return driverSource(className, TRAPPED_CONNECT);
    }

    private static String driverSource(String className) {
        return driverSource(className, REFUSED_CONNECT);
    }

    private static String driverSource(String className, String connectBody) {
        int lastDot = className.lastIndexOf('.');
        return DRIVER_TEMPLATE.formatted(className.substring(0, lastDot), className.substring(lastDot + 1), connectBody);
    }
}

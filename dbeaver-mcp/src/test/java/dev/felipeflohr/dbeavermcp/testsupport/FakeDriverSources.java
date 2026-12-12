package dev.felipeflohr.dbeavermcp.testsupport;

import java.util.Map;

public final class FakeDriverSources {

    public static final String DRIVER_CLASS = "com.example.fake.FakeDriver";
    public static final String VALUE_CLASS = "com.example.fake.FakeValue";

    private FakeDriverSources() {
    }

    public static Map<String, String> driverAndValue() {
        return Map.of(
                DRIVER_CLASS, """
                        package com.example.fake;

                        import java.sql.Connection;
                        import java.sql.Driver;
                        import java.sql.DriverPropertyInfo;
                        import java.sql.SQLException;
                        import java.sql.SQLFeatureNotSupportedException;
                        import java.util.Properties;
                        import java.util.logging.Logger;

                        public class FakeDriver implements Driver {
                            public Connection connect(String url, Properties info) throws SQLException {
                                throw new SQLException("fake driver never connects");
                            }
                            public boolean acceptsURL(String url) { return url.startsWith("jdbc:fake:"); }
                            public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) { return new DriverPropertyInfo[0]; }
                            public int getMajorVersion() { return 1; }
                            public int getMinorVersion() { return 0; }
                            public boolean jdbcCompliant() { return false; }
                            public Logger getParentLogger() throws SQLFeatureNotSupportedException { throw new SQLFeatureNotSupportedException(); }
                        }
                        """,
                VALUE_CLASS, """
                        package com.example.fake;

                        public class FakeValue {
                            public String toString() { return "fake value"; }
                        }
                        """
        );
    }
}

package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.Credentials;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import dev.felipeflohr.dbeavermcp.dialect.DialectSource;
import dev.felipeflohr.dbeavermcp.dialect.ResolvedDialect;
import dev.felipeflohr.dbeavermcp.driver.DriverSource;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;
import dev.felipeflohr.dbpeek.GenericDialect;
import dev.felipeflohr.dbpeek.api.Dialect;

import java.util.List;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;

public final class FakeConnections {

    private static final Dialect FAKE_DIALECT = new GenericDialect(FakeJdbc.class.getName());

    private FakeConnections() {
    }

    public static ResolvedConnection available(FakeJdbc driver) {
        return available(driver, FakeJdbc.URL);
    }

    public static ResolvedConnection available(FakeJdbc driver, String url) {
        return new ResolvedConnection(entry("General", "fake", "fake", "fake"), "fake", new Available(
                new ResolvedDriver(driver, FakeJdbc.class.getName(), FakeJdbc.class.getClassLoader(), DriverSource.DBEAVER, List.of()),
                new ResolvedDialect(FAKE_DIALECT, DialectSource.SCRIPT),
                url,
                new Credentials("reader", "pw")
        ));
    }

    public static ResolvedConnection unavailable(UnavailableReason reason, String detail) {
        return new ResolvedConnection(entry("General", "fake", "fake", "fake"), "fake", new Unavailable(reason, detail));
    }
}

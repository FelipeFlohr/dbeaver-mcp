package dev.felipeflohr.dbeavermcp.testsupport;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.Credentials;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshRoute;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import dev.felipeflohr.dbeavermcp.dialect.DialectSource;
import dev.felipeflohr.dbeavermcp.dialect.ResolvedDialect;
import dev.felipeflohr.dbeavermcp.driver.DriverSource;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;
import dev.felipeflohr.dbpeek.GenericDialect;
import dev.felipeflohr.dbpeek.api.Dialect;

import java.util.List;
import java.util.Optional;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;

public final class FakeConnections {

    private static final Dialect FAKE_DIALECT = new GenericDialect(FakeJdbc.class.getName());

    private FakeConnections() {
    }

    public static ResolvedConnection available(FakeJdbc driver) {
        return available(driver, FakeJdbc.URL);
    }

    public static ResolvedConnection available(FakeJdbc driver, String url) {
        return new ResolvedConnection(entry("General", "fake", "fake", "fake"), "fake", available(driver, url, Optional.empty()));
    }

    public static ResolvedConnection throughSsh(FakeJdbc driver, String name) {
        SshSettings settings = new SshSettings(List.of(new SshHop("bastion", 22, "tunnel", new Password(Optional.of("tunnel-secret")))));
        SshRoute route = new SshRoute(settings, new HostAndPort("db.internal", 5432), local -> FakeJdbc.URL + "?via=" + local);
        CatalogEntry entry = entry("General", name, "fake", "fake").withSsh(settings);
        return new ResolvedConnection(entry, name, available(driver, FakeJdbc.URL + "?direct", Optional.of(route)));
    }

    private static Available available(FakeJdbc driver, String url, Optional<SshRoute> route) {
        return new Available(
                new ResolvedDriver(driver, FakeJdbc.class.getName(), FakeJdbc.class.getClassLoader(), DriverSource.DBEAVER, List.of()),
                new ResolvedDialect(FAKE_DIALECT, DialectSource.SCRIPT),
                url,
                new Credentials("reader", "pw"),
                route
        );
    }

    public static ResolvedConnection unavailable(UnavailableReason reason, String detail) {
        return new ResolvedConnection(entry("General", "fake", "fake", "fake"), "fake", new Unavailable(reason, detail));
    }
}

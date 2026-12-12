package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.dialect.ResolvedDialect;
import dev.felipeflohr.dbeavermcp.driver.ResolvedDriver;

import java.util.Optional;

public sealed interface Availability permits Availability.Available, Availability.Unavailable {

    record Available(
            ResolvedDriver driver,
            ResolvedDialect dialect,
            String url,
            Credentials credentials,
            Optional<SshRoute> sshRoute
    ) implements Availability {}

    record Unavailable(
            UnavailableReason reason,
            String detail
    ) implements Availability {}
}

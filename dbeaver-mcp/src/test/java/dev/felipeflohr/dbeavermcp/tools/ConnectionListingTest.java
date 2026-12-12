package dev.felipeflohr.dbeavermcp.tools;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import dev.felipeflohr.dbeavermcp.catalog.ResolvedConnection;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.catalog.SshSettings;
import dev.felipeflohr.dbeavermcp.catalog.UnavailableReason;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;
import static org.assertj.core.api.Assertions.assertThat;

class ConnectionListingTest {

    @Test
    void sshConnectionReportsItsHops() {
        SshSettings ssh = new SshSettings(List.of(
                new SshHop("bastion", 22, "jumper", new Agent()),
                new SshHop("inner", 22, "tunnel", new Password(Optional.of("secret")))
        ));

        ConnectionListing listing = ConnectionListing.of(connection(entry("General", "erp").withSsh(ssh)));

        assertThat(listing.ssh()).isTrue();
        assertThat(listing.sshHops()).isEqualTo(2);
    }

    @Test
    void connectionWithoutSshHasNoHopCount() {
        ConnectionListing listing = ConnectionListing.of(connection(entry("General", "erp")));

        assertThat(listing.ssh()).isFalse();
        assertThat(listing.sshHops()).isNull();
    }

    private static ResolvedConnection connection(CatalogEntry entry) {
        return new ResolvedConnection(entry, entry.name(), new Unavailable(UnavailableReason.NO_DIALECT, "detail"));
    }
}

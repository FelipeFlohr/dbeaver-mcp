package dev.felipeflohr.dbeavermcp.catalog;

import java.util.List;

public record SshSettings(
        List<SshHop> hops
) {

    public SshSettings {
        hops = List.copyOf(hops);
    }
}

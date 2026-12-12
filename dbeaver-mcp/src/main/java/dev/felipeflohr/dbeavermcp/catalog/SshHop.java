package dev.felipeflohr.dbeavermcp.catalog;

public record SshHop(
        String host,
        int port,
        String user,
        SshAuth auth
) {

    public String address() {
        return user + "@" + host + ":" + port;
    }
}

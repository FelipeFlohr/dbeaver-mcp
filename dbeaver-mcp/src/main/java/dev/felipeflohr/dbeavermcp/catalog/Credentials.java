package dev.felipeflohr.dbeavermcp.catalog;

public record Credentials(
        String user,
        String password
) {

    private static final String MASK = "****";

    public static Credentials empty() {
        return new Credentials("", "");
    }

    @Override
    public String toString() {
        return "Credentials[user=" + user + ", password=" + MASK + "]";
    }
}

package dev.felipeflohr.dbeavermcp.database;

import dev.felipeflohr.dbpeek.api.Dialect;
import dev.felipeflohr.dbpeek.firebird.FirebirdDialect;
import dev.felipeflohr.dbpeek.oracle.OracleDialect;
import dev.felipeflohr.dbpeek.postgres.PostgresDialect;

import java.util.Map;
import java.util.Optional;

public final class OfficialDatabases {

    private static final Official POSTGRESQL = official("PostgreSQL", PostgresDialect.INSTANCE, "jdbc:postgresql://{host}[:{port}]/[{database}]", "5432");
    private static final Official ORACLE = official("Oracle", OracleDialect.INSTANCE, "jdbc:oracle:thin:@//{host}[:{port}]/{database}", "1521");
    private static final Official FIREBIRD = official("Firebird", FirebirdDialect.INSTANCE, "jdbc:firebirdsql://{host}:{port}/{file}", "3050");

    private static final Map<String, Official> BY_DBEAVER_ID = Map.of(
            "postgresql/postgres-jdbc", POSTGRESQL,
            "postgresql/postgresql", POSTGRESQL,
            "oracle/oracle_thin", ORACLE,
            "jaybird/jaybird", FIREBIRD,
            "generic/firebird_jaybird", FIREBIRD,
            "generic/firebird_jaybird3", FIREBIRD
    );

    private OfficialDatabases() {
    }

    public static Optional<Official> find(String provider, String driver) {
        return Optional.ofNullable(BY_DBEAVER_ID.get(provider + "/" + driver));
    }

    private static Official official(String name, Dialect dialect, String urlTemplate, String defaultPort) {
        return new Official(name, dialect, dialect.driverClassName(), urlTemplate, defaultPort);
    }

    public record Official(
            String name,
            Dialect dialect,
            String driverClassName,
            String urlTemplate,
            String defaultPort
    ) {}
}

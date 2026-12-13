package dev.felipeflohr.dbeavermcp.dialect;

import dev.felipeflohr.dbpeek.postgres.PostgresDialect;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenericDialectScriptTest {

    @Test
    void driverClassNameComesFromTheContext() {
        GenericDialectScript script = new GenericDialectScript() {};

        script.bind(new ScriptContext("org.sqlite.JDBC", Optional.empty()));

        assertThat(script.driverClassName()).isEqualTo("org.sqlite.JDBC");
        assertThat(script.official()).isEmpty();
    }

    @Test
    void officialDialectIsAvailableToDelegate() {
        GenericDialectScript script = new GenericDialectScript() {};

        script.bind(new ScriptContext("org.postgresql.Driver", Optional.of(PostgresDialect.INSTANCE)));

        assertThat(script.official()).contains(PostgresDialect.INSTANCE);
    }

    @Test
    void scriptHasNoTunnelUrlUnlessItOverridesTheHook() {
        GenericDialectScript script = new GenericDialectScript() {};

        assertThat(script.tunnelUrl("jdbc:custom:cluster=prod", "127.0.0.1", 40123)).isEmpty();
    }

    @Test
    void unboundScriptRefusesToNameItsDriver() {
        GenericDialectScript script = new GenericDialectScript() {};

        assertThatThrownBy(script::driverClassName).isInstanceOf(IllegalStateException.class);
    }
}

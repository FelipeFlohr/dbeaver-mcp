package dev.felipeflohr.dbeavermcp.url;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdbcUrlTemplateTest {

    private static final String POSTGRES = "jdbc:postgresql://{host}[:{port}]/[{database}]";

    @Test
    void postgresTemplateWithPort() {
        assertThat(JdbcUrlTemplate.expand(POSTGRES, Map.of("host", "db", "port", "5433", "database", "app")))
                .isEqualTo("jdbc:postgresql://db:5433/app");
    }

    @Test
    void postgresTemplateWithoutPortOrDatabase() {
        assertThat(JdbcUrlTemplate.expand(POSTGRES, Map.of("host", "db", "port", ""))).isEqualTo("jdbc:postgresql://db/");
    }

    @Test
    void mysqlTemplate() {
        assertThat(JdbcUrlTemplate.expand("jdbc:mysql://{host}[:{port}]/[{database}]", Map.of("host", "mysql", "port", "3306", "database", "shop")))
                .isEqualTo("jdbc:mysql://mysql:3306/shop");
    }

    @Test
    void firebirdTemplateUsesTheFileVariable() {
        assertThat(JdbcUrlTemplate.expand("jdbc:firebirdsql://{host}:{port}/{file}", Map.of("host", "fb", "port", "3050", "file", "/data/app.fdb")))
                .isEqualTo("jdbc:firebirdsql://fb:3050//data/app.fdb");
    }

    @Test
    void missingRequiredVariableFails() {
        assertThatThrownBy(() -> JdbcUrlTemplate.expand("jdbc:firebirdsql://{host}:{port}/{file}", Map.of("host", "fb", "port", "3050")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("{file}");
    }

    @Test
    void unterminatedOptionalSectionFails() {
        assertThatThrownBy(() -> JdbcUrlTemplate.expand("jdbc:x://{host}[:{port}", Map.of("host", "h")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

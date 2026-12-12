package dev.felipeflohr.dbeavermcp.url;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverDefinition;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverProvider;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionUrlsTest {

    private final ConnectionUrls urls = new ConnectionUrls();

    @Test
    void storedUrlWinsOverTemplate() throws UnresolvedUrlException {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", "jdbc:postgresql://stored/app", "ignored", "1", "x", Map.of());

        assertThat(urls.resolve(entry, drivers("postgresql", "postgres-jdbc", "jdbc:postgresql://{host}[:{port}]/[{database}]", "5432")))
                .isEqualTo("jdbc:postgresql://stored/app");
    }

    @Test
    void manualConnectionUsesTheDriverTemplate() throws UnresolvedUrlException {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", null, "db", "5433", "app", Map.of());

        assertThat(urls.resolve(entry, drivers("postgresql", "postgres-jdbc", "jdbc:postgresql://{host}[:{port}]/[{database}]", "5432")))
                .isEqualTo("jdbc:postgresql://db:5433/app");
    }

    @Test
    void missingPortFallsBackToTheDriverDefault() throws UnresolvedUrlException {
        CatalogEntry entry = entry("jaybird", "jaybird", null, "fb", null, "/data/app.fdb", Map.of());

        assertThat(urls.resolve(entry, drivers("jaybird", "jaybird", "jdbc:firebirdsql://{host}:{port}/{file}", "3050")))
                .isEqualTo("jdbc:firebirdsql://fb:3050//data/app.fdb");
    }

    @Test
    void oracleByServiceName() throws UnresolvedUrlException {
        CatalogEntry entry = entry("oracle", "oracle_thin", null, "ora", "1521", "FREEPDB1", Map.of());

        assertThat(urls.resolve(entry, noDrivers())).isEqualTo("jdbc:oracle:thin:@//ora:1521/FREEPDB1");
    }

    @Test
    void oracleBySid() throws UnresolvedUrlException {
        CatalogEntry entry = entry("oracle", "oracle_thin", null, "ora", "1521", "XE", Map.of("@dbeaver-sid-service@", "SID"));

        assertThat(urls.resolve(entry, noDrivers())).isEqualTo("jdbc:oracle:thin:@ora:1521:XE");
    }

    @Test
    void oracleWithoutPortUsesTheListenerDefault() throws UnresolvedUrlException {
        CatalogEntry entry = entry("oracle", "oracle_thin", null, "ora", "", "XE", Map.of());

        assertThat(urls.resolve(entry, noDrivers())).isEqualTo("jdbc:oracle:thin:@//ora:1521/XE");
    }

    @Test
    void officialDatabaseWithoutDbeaverTemplateUsesTheEmbeddedTemplate() throws UnresolvedUrlException {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", null, "db", null, "app", Map.of());

        assertThat(urls.resolve(entry, noDrivers())).isEqualTo("jdbc:postgresql://db:5432/app");
    }

    @Test
    void noUrlAndNoTemplateIsUnresolved() {
        CatalogEntry entry = entry("mysql", "mysql8", null, "db", "3306", "shop", Map.of());

        assertThatThrownBy(() -> urls.resolve(entry, noDrivers()))
                .isInstanceOf(UnresolvedUrlException.class)
                .hasMessageContaining("mysql/mysql8");
    }

    @Test
    void templateMissingARequiredFieldIsUnresolved() {
        CatalogEntry entry = entry("jaybird", "jaybird", null, "fb", "3050", null, Map.of());

        assertThatThrownBy(() -> urls.resolve(entry, drivers("jaybird", "jaybird", "jdbc:firebirdsql://{host}:{port}/{file}", "3050")))
                .isInstanceOf(UnresolvedUrlException.class)
                .hasMessageContaining("{file}");
    }

    private static CatalogEntry entry(String provider, String driver, String url, String host, String port, String database, Map<String, String> providerProperties) {
        return new CatalogEntry("General", "id", "conn", provider, driver, url, host, port, database, null, url == null ? "MANUAL" : "URL",
                Map.of(), providerProperties, Optional.empty(), Optional.empty());
    }

    private static DBeaverDrivers drivers(String provider, String driver, String sampleUrl, String port) {
        DBeaverDriverDefinition definition = new DBeaverDriverDefinition();
        definition.setId(driver);
        definition.setSampleUrl(sampleUrl);
        definition.setPort(port);
        Map<String, DBeaverDriverDefinition> definitions = new LinkedHashMap<>();
        definitions.put(driver, definition);
        Map<String, DBeaverDriverProvider> providers = new LinkedHashMap<>();
        providers.put(provider, new DBeaverDriverProvider(provider, definitions));
        return new DBeaverDrivers(providers);
    }

    private static DBeaverDrivers noDrivers() {
        return new DBeaverDrivers(new LinkedHashMap<>());
    }
}

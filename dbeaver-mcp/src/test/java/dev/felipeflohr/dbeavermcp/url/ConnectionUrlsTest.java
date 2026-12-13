package dev.felipeflohr.dbeavermcp.url;

import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverDefinition;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDriverProvider;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeavermcp.catalog.CatalogEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionUrlsTest {

    private static final Optional<HostAndPort> TUNNEL = Optional.of(new HostAndPort("127.0.0.1", 40123));
    private static final TunnelUrlHook NO_HOOK = TunnelUrlHook.NONE;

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

    @Test
    void templateIsExpandedWithTheTunnelEndpoint() throws UnresolvedUrlException {
        CatalogEntry postgres = entry("postgresql", "postgres-jdbc", null, "db.internal", "5433", "app", Map.of());
        CatalogEntry firebird = entry("jaybird", "jaybird", null, "fb.internal", null, "/data/app.fdb", Map.of());

        assertThat(urls.resolve(postgres, drivers("postgresql", "postgres-jdbc", "jdbc:postgresql://{host}[:{port}]/[{database}]", "5432"), TUNNEL, NO_HOOK))
                .isEqualTo("jdbc:postgresql://127.0.0.1:40123/app");
        assertThat(urls.resolve(firebird, drivers("jaybird", "jaybird", "jdbc:firebirdsql://{host}:{port}/{file}", "3050"), TUNNEL, NO_HOOK))
                .isEqualTo("jdbc:firebirdsql://127.0.0.1:40123//data/app.fdb");
    }

    @Test
    void oracleServiceAndSidUseTheTunnelEndpoint() throws UnresolvedUrlException {
        CatalogEntry service = entry("oracle", "oracle_thin", null, "ora.internal", "1521", "FREEPDB1", Map.of());
        CatalogEntry sid = entry("oracle", "oracle_thin", null, "ora.internal", "1521", "XE", Map.of("@dbeaver-sid-service@", "SID"));

        assertThat(urls.resolve(service, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:oracle:thin:@//127.0.0.1:40123/FREEPDB1");
        assertThat(urls.resolve(sid, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:oracle:thin:@127.0.0.1:40123:XE");
    }

    @Test
    void manualUrlHasItsHostAndPortReplaced() throws UnresolvedUrlException {
        CatalogEntry withPort = entry("postgresql", "postgres-jdbc", "jdbc:postgresql://db.internal:5433/app?ssl=false", "db.internal", "5433", "app", Map.of());
        CatalogEntry withoutPort = entry("postgresql", "postgres-jdbc", "jdbc:postgresql://db.internal/app", "db.internal", null, "app", Map.of());

        assertThat(urls.resolve(withPort, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:postgresql://127.0.0.1:40123/app?ssl=false");
        assertThat(urls.resolve(withoutPort, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:postgresql://127.0.0.1:40123/app");
    }

    @Test
    void hostInsideAnotherWordIsNotReplaced() throws UnresolvedUrlException {
        CatalogEntry entry = entry("mysql", "mysql8", "jdbc:mysql:loadbalance://db:3306/db", "db", "3306", "db", Map.of());

        assertThat(urls.resolve(entry, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:mysql:loadbalance://127.0.0.1:40123/db");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:mysql:loadbalance://db:3306,db2:3306/shop",
            "jdbc:mysql:replication://db2:3306,db:3306/shop",
            "jdbc:postgresql://db:3306,db2:3306/shop",
            "jdbc:oracle:thin:@(DESCRIPTION=(ADDRESS=(PROTOCOL=TCP)(HOST=db)(PORT=3306))(CONNECT_DATA=(SERVICE_NAME=shop)))",
            "jdbc:postgresql://db:6543/shop"
    })
    void urlThatCannotBeFullyRoutedThroughOneTunnelIsUnresolved(String url) {
        CatalogEntry entry = entry("custom", "custom", url, "db", "3306", "shop", Map.of());

        assertThatThrownBy(() -> urls.resolve(entry, noDrivers(), TUNNEL, NO_HOOK)).isInstanceOf(UnresolvedUrlException.class);
    }

    @Test
    void hostWithoutPortInTheUrlIsReplacedWithTheTunnelAddress() throws UnresolvedUrlException {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", "jdbc:postgresql://db/shop?ssl=false", "db", "5432", "shop", Map.of());

        assertThat(urls.resolve(entry, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:postgresql://127.0.0.1:40123/shop?ssl=false");
    }

    @Test
    void oracleSidUrlKeepsItsSidAfterTheAddress() throws UnresolvedUrlException {
        CatalogEntry entry = entry("oracle", "oracle_thin", "jdbc:oracle:thin:@ora:1521:XE", "ora", "1521", "XE", Map.of());

        assertThat(urls.resolve(entry, noDrivers(), TUNNEL, NO_HOOK)).isEqualTo("jdbc:oracle:thin:@127.0.0.1:40123:XE");
    }

    @Test
    void manualUrlWithoutTheHostFallsBackToTheScriptHook() throws UnresolvedUrlException {
        CatalogEntry entry = entry("custom", "custom", "jdbc:custom:cluster=prod", "db.internal", "7000", null, Map.of());
        TunnelUrlHook hook = (originalUrl, localHost, localPort) -> Optional.of(originalUrl + ";via=" + localHost + ":" + localPort);

        assertThat(urls.resolve(entry, noDrivers(), TUNNEL, hook)).isEqualTo("jdbc:custom:cluster=prod;via=127.0.0.1:40123");
    }

    @Test
    void unresolvableTunnelUrlIsUnavailableAndNeverConnectsDirectly() {
        CatalogEntry entry = entry("custom", "custom", "jdbc:custom:cluster=prod", "db.internal", "7000", null, Map.of());

        assertThatThrownBy(() -> urls.resolve(entry, noDrivers(), TUNNEL, NO_HOOK))
                .isInstanceOf(UnresolvedUrlException.class)
                .hasMessageContaining("SSH tunnel")
                .hasMessageNotContaining("jdbc:custom:cluster=prod");
    }

    @Test
    void noTunnelKeepsTheDirectUrl() throws UnresolvedUrlException {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", null, "db", null, "app", Map.of());

        assertThat(urls.resolve(entry, noDrivers(), Optional.empty(), NO_HOOK)).isEqualTo("jdbc:postgresql://db:5432/app");
    }

    @Test
    void databaseAddressUsesTheDriverDefaultPort() throws UnresolvedUrlException {
        CatalogEntry entry = entry("jaybird", "jaybird", null, "fb.internal", "", "/data/app.fdb", Map.of());

        assertThat(urls.databaseAddress(entry, drivers("jaybird", "jaybird", "jdbc:firebirdsql://{host}:{port}/{file}", "3050")))
                .isEqualTo(new HostAndPort("fb.internal", 3050));
    }

    @Test
    void databaseAddressNeedsAHost() {
        CatalogEntry entry = entry("postgresql", "postgres-jdbc", "jdbc:postgresql://db/app", null, null, "app", Map.of());

        assertThatThrownBy(() -> urls.databaseAddress(entry, noDrivers()))
                .isInstanceOf(UnresolvedUrlException.class)
                .hasMessageContaining("host");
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

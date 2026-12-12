package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Available;
import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolder;
import dev.felipeflohr.dbeavermcp.database.DatabaseFolders;
import dev.felipeflohr.dbeavermcp.dialect.DialectResolver;
import dev.felipeflohr.dbeavermcp.dialect.DialectSource;
import dev.felipeflohr.dbeavermcp.driver.DriverCatalog;
import dev.felipeflohr.dbeavermcp.driver.DriverResolver;
import dev.felipeflohr.dbeavermcp.driver.DriverSource;
import dev.felipeflohr.dbeavermcp.ssh.SshAgents;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverDriversFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import dev.felipeflohr.dbeavermcp.testsupport.FakeAgents;
import dev.felipeflohr.dbeavermcp.testsupport.FakeDriverSources;
import dev.felipeflohr.dbeavermcp.testsupport.SshKeyFiles;
import dev.felipeflohr.dbeavermcp.testsupport.TestJars;
import dev.felipeflohr.dbeavermcp.url.ConnectionUrls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionCatalogTest {

    private static final String TRAP_DRIVER = "com.example.trap.TrapDriver";
    private static final String MINIMAL_SCRIPT = """
            import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

            class Minimal extends GenericDialectScript {}
            new Minimal()
            """;

    @TempDir
    private Path root;

    private DbeaverWorkspaceFixture workspace;
    private SshAgents agents = FakeAgents.running();
    private DbeaverDriversFixture dbeaver;
    private Path installDir;
    private DriverResolver driverResolver;

    @BeforeEach
    void createFixtures() {
        workspace = new DbeaverWorkspaceFixture(root.resolve("workspace"));
        dbeaver = new DbeaverDriversFixture(root.resolve("dbeaver"));
        installDir = root.resolve("install");
    }

    @AfterEach
    void closeDriverLoaders() {
        if (driverResolver != null) {
            driverResolver.close();
        }
    }

    @Test
    void officialConnectionIsAvailable() {
        workspace.project("General").connection("pg").name("erp").host("db").port("5432").database("app").user("reader").password("pw");

        ResolvedConnection connection = onlyConnection();

        Available available = (Available) connection.availability();
        assertThat(connection.displayName()).isEqualTo("erp");
        assertThat(available.url()).isEqualTo("jdbc:postgresql://db:5432/app");
        assertThat(available.driver().source()).isEqualTo(DriverSource.EMBEDDED);
        assertThat(available.dialect().source()).isEqualTo(DialectSource.OFFICIAL);
        assertThat(available.credentials()).isEqualTo(new Credentials("reader", "pw"));
    }

    @Test
    void passwordTunnelIsAvailable() {
        sshConnection().ssh("bastion", 22, "PASSWORD").sshUser("tunnel").sshPassword("tunnel-secret");

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void passwordNotSavedIsUnavailable() {
        sshConnection().ssh("bastion", 22, "PASSWORD").sshUser("tunnel").sshPassword("tunnel-secret").sshSavePassword(false);

        assertUnavailable(UnavailableReason.SSH_CREDENTIALS_NOT_SAVED, "tunnel@bastion:22");
    }

    @Test
    void jumpServerPasswordNotSavedIsUnavailable() {
        sshConnection().ssh("inner", 22, "PUBLIC_KEY").sshKey(SshKeyFiles.plainKey(root.resolve("inner")).toString()).sshUser("tunnel")
                .jump("bastion", 22, "jumper", "PASSWORD", null, null);

        assertUnavailable(UnavailableReason.SSH_CREDENTIALS_NOT_SAVED, "jumper@bastion:22");
    }

    @Test
    void keyWithoutPassphraseIsAvailable() {
        sshConnection().ssh("bastion", 22, "PUBLIC_KEY").sshKey(SshKeyFiles.plainKey(root.resolve("id_plain")).toString()).sshUser("tunnel");

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void encryptedKeyWithSavedPassphraseIsAvailable() {
        Path key = SshKeyFiles.encryptedKey(root.resolve("id_protected"), "key-passphrase");
        sshConnection().ssh("bastion", 22, "PUBLIC_KEY").sshKey(key.toString()).sshUser("tunnel").sshPassword("key-passphrase");

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void encryptedKeyWithoutSavedPassphraseIsUnavailable() {
        Path key = SshKeyFiles.encryptedKey(root.resolve("id_protected"), "key-passphrase");
        sshConnection().ssh("bastion", 22, "PUBLIC_KEY").sshKey(key.toString()).sshUser("tunnel");

        assertUnavailable(UnavailableReason.SSH_CREDENTIALS_NOT_SAVED, "passphrase");
    }

    @Test
    void missingKeyFileIsUnavailable() {
        Path missing = root.resolve("missing_key");
        sshConnection().ssh("bastion", 22, "PUBLIC_KEY").sshKey(missing.toString()).sshUser("tunnel");

        assertUnavailable(UnavailableReason.SSH_KEY_NOT_FOUND, missing.toString());
    }

    @Test
    void keyAuthWithoutAKeyFileIsUnavailable() {
        sshConnection().ssh("bastion", 22, "PUBLIC_KEY").sshUser("tunnel");

        assertUnavailable(UnavailableReason.SSH_KEY_NOT_FOUND, "tunnel@bastion:22");
    }

    @Test
    void agentNeedsNoSecrets() {
        sshConnection().ssh("bastion", 22, "AGENT").sshUser("tunnel");

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void agentWithoutRunningAgentIsUnavailable() {
        agents = FakeAgents.none();
        sshConnection().ssh("bastion", 22, "AGENT").sshUser("tunnel");

        assertUnavailable(UnavailableReason.SSH_AGENT_NOT_FOUND, "tunnel@bastion:22");
    }

    @Test
    void disabledSshTunnelDoesNotMakeTheConnectionUnavailable() {
        sshConnection().ssh("bastion", 22, "PASSWORD").sshEnabled(false);

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void connectionWithoutSavedPasswordIsUnavailable() {
        workspace.project("General").connection("pg").host("db").database("app").user("reader").password("pw").savePassword(false);

        assertUnavailable(UnavailableReason.CREDENTIALS_NOT_SAVED, "Save password");
    }

    @Test
    void emptySavedPasswordIsAvailable() {
        workspace.project("General").connection("pg").host("db").database("app").user("reader").password("");

        Available available = (Available) onlyConnection().availability();

        assertThat(available.credentials()).isEqualTo(new Credentials("reader", ""));
    }

    @Test
    void communityConnectionWithoutDriverIsUnavailable() {
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").url("jdbc:mysql://db/shop").user("u").password("p");

        assertUnavailable(UnavailableReason.DRIVER_NOT_FOUND, "open the connection once in DBeaver");
    }

    @Test
    void communityConnectionWithoutScriptHasNoDialect() {
        downloadedTrapDriver();
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").url("jdbc:mysql://db/shop").user("u").password("p");

        assertUnavailable(UnavailableReason.NO_DIALECT, "no dialect for mysql/mysql8; create databases/mysql/dialect.groovy");
    }

    @Test
    void scriptErrorShowsCompilerMessage() throws IOException {
        downloadedTrapDriver();
        script("mysql", "class Broken extends {");
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").url("jdbc:mysql://db/shop").user("u").password("p");

        assertUnavailable(UnavailableReason.SCRIPT_ERROR, "dialect.groovy");
    }

    @Test
    void sshConnectionWhoseUrlCannotUseTheTunnelIsUnresolved() throws IOException {
        downloadedTrapDriver();
        script("mysql", MINIMAL_SCRIPT);
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").host("db").port("3306")
                .url("jdbc:mysql:loadbalance://primary,replica/shop").user("u").password("p")
                .ssh("bastion", 22, "AGENT").sshUser("tunnel");

        assertUnavailable(UnavailableReason.URL_UNRESOLVED, "SSH tunnel");
    }

    @Test
    void scriptHookRoutesAnUnusualUrlThroughTheTunnel() throws IOException {
        downloadedTrapDriver();
        script("mysql", """
                import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

                class Routed extends GenericDialectScript {
                    Optional<String> tunnelUrl(String originalUrl, String localHost, int localPort) {
                        Optional.of("jdbc:mysql://" + localHost + ":" + localPort + "/shop")
                    }
                }
                new Routed()
                """);
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").host("db").port("3306")
                .url("jdbc:mysql:loadbalance://primary,replica/shop").user("u").password("p")
                .ssh("bastion", 22, "AGENT").sshUser("tunnel");

        assertThat(onlyConnection().availability()).isInstanceOf(Available.class);
    }

    @Test
    void sshConnectionWithoutHostIsUnresolved() {
        workspace.project("General").connection("pg").url("jdbc:postgresql://db/app").user("reader").password("pw")
                .ssh("bastion", 22, "AGENT").sshUser("tunnel");

        assertUnavailable(UnavailableReason.URL_UNRESOLVED, "no host and port");
    }

    @Test
    void connectionWithoutUrlOrTemplateIsUnresolved() throws IOException {
        downloadedTrapDriver();
        script("mysql", MINIMAL_SCRIPT);
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").host("db").user("u").password("p");

        assertUnavailable(UnavailableReason.URL_UNRESOLVED, "no URL");
    }

    @Test
    void listingNeverOpensADatabaseConnection() throws IOException {
        downloadedTrapDriver();
        script("mysql", MINIMAL_SCRIPT);
        workspace.project("General").connection("mysql").provider("mysql").driver("mysql8").url("jdbc:fake:shop").user("u").password("p");

        Available available = (Available) onlyConnection().availability();

        assertThat(available.driver().source()).isEqualTo(DriverSource.DBEAVER);
        assertThat(available.dialect().source()).isEqualTo(DialectSource.SCRIPT);
    }

    @Test
    void duplicatedNamesAreQualifiedAndResolvable() throws UnknownConnectionException {
        workspace.project("General").connection("a").name("erp").host("db").database("app").user("u").password("p");
        workspace.project("Clients").connection("b").name("erp").host("other").database("app").user("u").password("p");

        ConnectionCatalog catalog = catalog();

        assertThat(catalog.list()).extracting(ResolvedConnection::displayName).containsExactly("General/erp", "Clients/erp");
        assertThat(catalog.get("Clients/erp").entry().host()).isEqualTo("other");
    }

    @Test
    void unknownConnectionNameFails() {
        workspace.project("General").connection("a").name("erp").host("db").database("app").user("u").password("p");

        assertThatThrownBy(() -> catalog().get("billing")).isInstanceOf(UnknownConnectionException.class);
    }

    private void assertUnavailable(UnavailableReason reason, String detail) {
        Unavailable unavailable = (Unavailable) onlyConnection().availability();
        assertThat(unavailable.reason()).isEqualTo(reason);
        assertThat(unavailable.detail()).contains(detail);
    }

    private ResolvedConnection onlyConnection() {
        List<ResolvedConnection> connections = catalog().list();
        assertThat(connections).hasSize(1);
        return connections.getFirst();
    }

    @Test
    void unexpectedFailureResolvingOneConnectionOnlyMakesThatOneUnavailable() {
        workspace.project("General")
                .connection("pg-1").name("erp").host("db").port("5432").database("app").user("reader").password("pw")
                .and()
                .connection("my-1").name("legacy").provider("mysql").driver("mysql8").url("jdbc:mysql://legacy/app").user("reader").password("pw");
        DatabaseFolders unreadableMysqlFolder = new DatabaseFolders(Optional.of(installDir)) {
            @Override
            public Optional<DatabaseFolder> find(String provider, String driver) {
                if ("mysql".equals(provider)) {
                    throw new UncheckedIOException(new IOException("access denied"));
                }
                return super.find(provider, driver);
            }
        };

        List<ResolvedConnection> connections = catalog(unreadableMysqlFolder).list();

        assertThat(connections.getFirst().availability()).isInstanceOf(Available.class);
        Unavailable legacy = (Unavailable) connections.get(1).availability();
        assertThat(legacy.reason()).isEqualTo(UnavailableReason.UNEXPECTED_ERROR);
        assertThat(legacy.detail()).contains("access denied");
    }

    private ConnectionFixture sshConnection() {
        return workspace.project("General").connection("pg").host("db").database("app").user("reader").password("pw");
    }

    private ConnectionCatalog catalog() {
        return catalog(new DatabaseFolders(Optional.of(installDir)));
    }

    private ConnectionCatalog catalog(DatabaseFolders folders) {
        workspace.write();
        dbeaver.write();
        DriverCatalog driverCatalog = new DriverCatalog(dbeaver.driversFile(), dbeaver.driversHome(), Optional.of(dbeaver.home()));
        driverResolver = new DriverResolver(driverCatalog);
        return new ConnectionCatalog(
                new DbeaverReader(Optional.of(workspace.root())),
                folders,
                driverCatalog,
                driverResolver,
                new DialectResolver(),
                new ConnectionUrls(),
                agents
        );
    }

    private void downloadedTrapDriver() {
        Path jar = TestJars.build(root, "trap.jar", Map.of(TRAP_DRIVER, FakeDriverSources.trappingDriver(TRAP_DRIVER)));
        dbeaver.downloaded("mysql", "mysql8", TRAP_DRIVER, List.of(jar));
    }

    private void script(String provider, String source) throws IOException {
        Path folder = Files.createDirectories(installDir.resolve("databases").resolve(provider));
        Files.writeString(folder.resolve("dialect.groovy"), source);
    }
}

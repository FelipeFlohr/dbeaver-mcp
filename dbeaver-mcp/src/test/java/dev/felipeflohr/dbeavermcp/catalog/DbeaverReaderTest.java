package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class DbeaverReaderTest {

    @TempDir
    private Path workspaceRoot;

    @Test
    void readsConnectionsFromEveryProject() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("General").connection("pg-1").name("erp").host("db").port("5432").database("app")
                .property("ApplicationName", "dbeaver").user("reader").password("pw");
        workspace.project("Clients").connection("ora-1").name("legacy").provider("oracle").driver("oracle_thin")
                .url("jdbc:oracle:thin:@//legacy:1521/XE").user("scott").password("tiger");
        workspace.write();

        List<CatalogEntry> entries = reader().read();

        assertThat(entries).extracting(CatalogEntry::project, CatalogEntry::name)
                .containsExactly(tuple("General", "erp"), tuple("Clients", "legacy"));
        CatalogEntry erp = entries.getFirst();
        assertThat(erp.id()).isEqualTo("pg-1");
        assertThat(erp.provider()).isEqualTo("postgresql");
        assertThat(erp.driver()).isEqualTo("postgres-jdbc");
        assertThat(erp.host()).isEqualTo("db");
        assertThat(erp.port()).isEqualTo("5432");
        assertThat(erp.database()).isEqualTo("app");
        assertThat(erp.configurationType()).isEqualTo("MANUAL");
        assertThat(erp.properties()).containsEntry("ApplicationName", "dbeaver");
        assertThat(erp.ssh()).isEmpty();
        assertThat(entries.get(1).url()).isEqualTo("jdbc:oracle:thin:@//legacy:1521/XE");
    }

    @Test
    void joinsCredentialsByConnectionIdWithinTheSameProject() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("General").connection("shared-id").name("first").user("alice").password("one");
        workspace.project("Other").connection("shared-id").name("second").user("bob").password("two");
        workspace.write();

        List<CatalogEntry> entries = reader().read();

        assertThat(entries).extracting(entry -> entry.credentials().orElseThrow())
                .containsExactly(new Credentials("alice", "one"), new Credentials("bob", "two"));
    }

    @Test
    void connectionWithoutSavedPasswordHasNoCredentials() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("General").connection("pg-1").user("reader").password("pw").savePassword(false);
        workspace.write();

        assertThat(reader().read().getFirst().credentials()).isEmpty();
    }

    @Test
    void savedConnectionWithoutStoredSecretsHasEmptyCredentials() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("General").connection("sqlite-1").provider("generic").driver("sqlite_jdbc").url("jdbc:sqlite:/tmp/app.db");
        workspace.write();

        assertThat(reader().read().getFirst().credentials()).contains(new Credentials("", ""));
    }

    @Test
    void brokenProjectIsSkippedAndOthersAreRead() throws Exception {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("Broken").connection("pg-1").user("reader").password("pw");
        workspace.project("General").connection("pg-2").name("healthy").user("reader").password("pw");
        workspace.write();
        Files.writeString(workspace.dbeaverFolder("Broken").resolve(DbeaverWorkspaceFixture.MAIN_DATA_SOURCES_FILE), "{ not json");

        assertThat(reader().read()).extracting(CatalogEntry::name).containsExactly("healthy");
    }

    @Test
    void readsConnectionsFromExtraDataSourcesFiles() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(workspaceRoot);
        workspace.project("General").connection("main").name("main").user("u").password("p")
                .and().connection("extra").name("extra").inFile("data-sources-team.json").user("u").password("p");
        workspace.write();

        assertThat(reader().read()).extracting(CatalogEntry::name).containsExactly("main", "extra");
    }

    @Test
    void missingWorkspaceYieldsNoConnections() {
        assertThat(new DbeaverReader(Optional.of(workspaceRoot.resolve("missing"))).read()).isEmpty();
    }

    private DbeaverReader reader() {
        return new DbeaverReader(Optional.of(workspaceRoot));
    }

    @Test
    void credentialsToStringMasksPassword() {
        assertThat(new Credentials("reader", "secret")).asString().contains("reader").doesNotContain("secret");
    }
}

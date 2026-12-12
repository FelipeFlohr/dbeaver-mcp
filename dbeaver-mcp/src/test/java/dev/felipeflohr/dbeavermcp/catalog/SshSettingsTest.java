package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture.ConnectionFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SshSettingsTest {

    @TempDir
    private Path root;

    private DbeaverWorkspaceFixture workspace;
    private ConnectionFixture connection;

    @BeforeEach
    void createConnection() {
        workspace = new DbeaverWorkspaceFixture(root.resolve("workspace"));
        connection = workspace.project("General").connection("pg").host("db").database("app").user("reader").password("pw");
    }

    @Test
    void passwordTunnelBecomesOneHop() {
        connection.ssh("bastion", 2222, "PASSWORD").sshUser("tunnel").sshPassword("tunnel-secret");

        assertThat(hops()).containsExactly(new SshHop("bastion", 2222, "tunnel", new Password(Optional.of("tunnel-secret"))));
    }

    @Test
    void jumpServersComeBeforeTheFinalServer() {
        connection.ssh("inner", 22, "PASSWORD").sshUser("tunnel").sshPassword("inner-secret")
                .jump("bastion", 2200, "jumper", "PUBLIC_KEY", "/keys/bastion", "bastion-passphrase")
                .jump("middle", 22, "hopper", "AGENT", null, null);

        assertThat(hops()).containsExactly(
                new SshHop("bastion", 2200, "jumper", new Key(Path.of("/keys/bastion"), Optional.of("bastion-passphrase"))),
                new SshHop("middle", 22, "hopper", new Agent()),
                new SshHop("inner", 22, "tunnel", new Password(Optional.of("inner-secret")))
        );
    }

    @Test
    void keyPassphraseIsTheSavedSshPassword() {
        connection.ssh("bastion", 22, "PUBLIC_KEY").sshKey("/keys/id_rsa").sshUser("tunnel").sshPassword("passphrase");

        assertThat(hops().getFirst().auth()).isEqualTo(new Key(Path.of("/keys/id_rsa"), Optional.of("passphrase")));
    }

    @Test
    void unsavedSshPasswordIsAbsent() {
        connection.ssh("bastion", 22, "PASSWORD").sshUser("tunnel").sshPassword("tunnel-secret").sshSavePassword(false);

        assertThat(hops().getFirst().auth()).isEqualTo(new Password(Optional.empty()));
    }

    @Test
    void disabledTunnelIsNoSsh() {
        connection.ssh("bastion", 22, "PASSWORD").sshUser("tunnel").sshPassword("tunnel-secret").sshEnabled(false);

        assertThat(onlyEntry().ssh()).isEmpty();
        assertThat(onlyEntry().sshEnabled()).isFalse();
    }

    @Test
    void sshSecretsAreMaskedInToString() {
        SshSettings settings = new SshSettings(List.of(
                new SshHop("bastion", 22, "jumper", new Key(Path.of("/keys/bastion"), Optional.of("bastion-passphrase"))),
                new SshHop("inner", 22, "tunnel", new Password(Optional.of("inner-secret")))
        ));

        assertThat(settings.toString())
                .doesNotContain("bastion-passphrase")
                .doesNotContain("inner-secret")
                .contains(Path.of("/keys/bastion").toString())
                .contains("****");
    }

    private List<SshHop> hops() {
        return onlyEntry().ssh().orElseThrow().hops();
    }

    private CatalogEntry onlyEntry() {
        workspace.write();
        return new DbeaverReader(Optional.of(workspace.root())).read().getFirst();
    }
}

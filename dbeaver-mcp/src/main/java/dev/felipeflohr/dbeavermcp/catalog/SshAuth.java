package dev.felipeflohr.dbeavermcp.catalog;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.Optional;

public sealed interface SshAuth permits SshAuth.Password, SshAuth.Key, SshAuth.Agent {

    String MASK = "****";

    record Password(
            Optional<String> password
    ) implements SshAuth {

        @Override
        public String toString() {
            return "Password[password=" + password.map(secret -> MASK).orElse("not saved") + "]";
        }
    }

    record Key(
            Path keyPath,
            Optional<String> passphrase
    ) implements SshAuth {

        @Override
        public String toString() {
            return "Key[keyPath=" + keyPath + ", passphrase=" + passphrase.map(secret -> MASK).orElse("not saved") + "]";
        }
    }

    record Agent() implements SshAuth {}
}

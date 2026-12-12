package dev.felipeflohr.dbeavermcp.catalog;

import dev.felipeflohr.dbeavermcp.catalog.Availability.Unavailable;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Agent;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Key;
import dev.felipeflohr.dbeavermcp.catalog.SshAuth.Password;
import dev.felipeflohr.dbeavermcp.ssh.SshAgents;
import dev.felipeflohr.dbeavermcp.ssh.SshKeys;

import java.nio.file.Files;
import java.util.Optional;

final class SshReadiness {

    private static final String SAVE_CREDENTIALS = "; enable Save credentials in the connection's SSH settings in DBeaver";

    private SshReadiness() {
    }

    static Optional<Unavailable> check(SshSettings settings, SshAgents agents) {
        return settings.hops().stream()
                .map(hop -> check(hop, agents))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private static Optional<Unavailable> check(SshHop hop, SshAgents agents) {
        return switch (hop.auth()) {
            case Password password when password.password().isEmpty() -> Optional.of(new Unavailable(
                    UnavailableReason.SSH_CREDENTIALS_NOT_SAVED,
                    "the SSH password for " + hop.address() + " is not saved" + SAVE_CREDENTIALS
            ));
            case Password password -> Optional.empty();
            case Key key -> check(hop, key);
            case Agent agent when !agents.isAvailable() -> Optional.of(new Unavailable(
                    UnavailableReason.SSH_AGENT_NOT_FOUND,
                    "no running SSH agent was found for " + hop.address() + "; start ssh-agent (SSH_AUTH_SOCK), the Windows OpenSSH agent or Pageant"
            ));
            case Agent agent -> Optional.empty();
        };
    }

    private static Optional<Unavailable> check(SshHop hop, Key key) {
        if (key.keyPath() == null) {
            return Optional.of(new Unavailable(
                    UnavailableReason.SSH_KEY_NOT_FOUND,
                    "no private key file is configured for " + hop.address()
            ));
        }
        if (!Files.isRegularFile(key.keyPath())) {
            return Optional.of(new Unavailable(
                    UnavailableReason.SSH_KEY_NOT_FOUND,
                    "the private key file " + key.keyPath() + " for " + hop.address() + " does not exist"
            ));
        }
        if (key.passphrase().isEmpty() && SshKeys.isEncrypted(key.keyPath())) {
            return Optional.of(new Unavailable(
                    UnavailableReason.SSH_CREDENTIALS_NOT_SAVED,
                    "the passphrase of the private key " + key.keyPath() + " for " + hop.address() + " is not saved" + SAVE_CREDENTIALS
            ));
        }
        return Optional.empty();
    }
}

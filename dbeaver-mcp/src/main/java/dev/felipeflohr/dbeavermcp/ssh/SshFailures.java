package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.JSchException;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;
import dev.felipeflohr.dbeavermcp.url.HostAndPort;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

final class SshFailures {

    static final int NO_OPEN_FAILURE_CODE = -1;
    private static final String PUTTY_HEADER = "PuTTY-User-Key-File-";
    private static final int ADMINISTRATIVELY_PROHIBITED = 1;
    private static final String PKCS8_ENCRYPTED_HEADER = "-----BEGIN ENCRYPTED PRIVATE KEY-----";

    private SshFailures() {
    }

    static SshTunnelException connecting(int index, SshHop hop, JSchException e) {
        String message = String.valueOf(e.getMessage());
        String lowerCase = message.toLowerCase(Locale.ROOT);
        if (lowerCase.contains("auth fail") || lowerCase.contains("auth cancel") || lowerCase.contains("authentication failures")) {
            return new SshTunnelException(Reason.AUTHENTICATION, index, hop, "authentication failed (" + message + ")");
        }
        return new SshTunnelException(Reason.NETWORK, index, hop, "cannot connect (" + message + ")");
    }

    static SshTunnelException forwarding(int index, SshHop hop, HostAndPort destination, int openFailureCode, JSchException e) {
        if (openFailureCode == ADMINISTRATIVELY_PROHIBITED) {
            return new SshTunnelException(Reason.FORWARDING_REFUSED, index, hop,
                    "the server refused to forward to " + destination + " (" + e.getMessage() + ")");
        }
        return new SshTunnelException(Reason.NETWORK, index, hop,
                "the SSH server cannot reach " + destination + " (" + e.getMessage() + ")");
    }

    static SshTunnelException unreadableKey(int index, SshHop hop, Path keyPath, JSchException e) {
        if (!Files.isRegularFile(keyPath)) {
            return new SshTunnelException(Reason.KEY, index, hop, "the private key " + keyPath + " does not exist");
        }
        if (isPuttyKey(keyPath)) {
            return new SshTunnelException(Reason.KEY, index, hop, "the private key " + keyPath
                    + " is a PuTTY .ppk file that cannot be read (" + e.getMessage() + "); convert it to OpenSSH format with: puttygen \""
                    + keyPath + "\" -O private-openssh -o \"" + keyPath + ".openssh\" and point DBeaver at the new file");
        }
        return new SshTunnelException(Reason.KEY, index, hop, "the private key " + keyPath + " cannot be read (" + e.getMessage() + ")");
    }

    static SshTunnelException undecryptableKey(int index, SshHop hop, Path keyPath) {
        if (firstLine(keyPath).startsWith(PKCS8_ENCRYPTED_HEADER)) {
            return new SshTunnelException(Reason.KEY, index, hop, "the private key " + keyPath
                    + " cannot be opened: the saved passphrase is wrong, or the key is an encrypted PKCS#8 file in a format the SSH library cannot decrypt"
                    + " (ed25519, or the older PBES1 encryption); convert it to OpenSSH format with: ssh-keygen -p -f \"" + keyPath + "\"");
        }
        return new SshTunnelException(Reason.KEY, index, hop, "the private key " + keyPath + " cannot be opened with the saved passphrase");
    }

    private static boolean isPuttyKey(Path keyPath) {
        return firstLine(keyPath).startsWith(PUTTY_HEADER);
    }

    private static String firstLine(Path keyPath) {
        try (BufferedReader reader = Files.newBufferedReader(keyPath, StandardCharsets.ISO_8859_1)) {
            String line = reader.readLine();
            return line == null ? "" : line;
        } catch (IOException e) {
            return "";
        }
    }
}

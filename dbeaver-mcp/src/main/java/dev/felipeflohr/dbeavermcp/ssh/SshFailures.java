package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.JSchException;
import dev.felipeflohr.dbeavermcp.catalog.SshHop;
import dev.felipeflohr.dbeavermcp.ssh.SshTunnelException.Reason;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

final class SshFailures {

    private static final String PUTTY_HEADER = "PuTTY-User-Key-File-";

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

    private static boolean isPuttyKey(Path keyPath) {
        try (BufferedReader reader = Files.newBufferedReader(keyPath, StandardCharsets.ISO_8859_1)) {
            String firstLine = reader.readLine();
            return firstLine != null && firstLine.startsWith(PUTTY_HEADER);
        } catch (IOException e) {
            return false;
        }
    }
}

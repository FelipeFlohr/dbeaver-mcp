package dev.felipeflohr.dbeavermcp.testsupport;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.KeyPair;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class SshKeyFiles {

    private SshKeyFiles() {
    }

    public static Path plainKey(Path file) {
        return write(file, null);
    }

    public static Path encryptedKey(Path file, String passphrase) {
        return write(file, passphrase);
    }

    private static Path write(Path file, String passphrase) {
        try {
            KeyPair keyPair = KeyPair.genKeyPair(new JSch(), KeyPair.ECDSA, 256);
            if (passphrase == null) {
                keyPair.writePrivateKey(file.toString());
            } else {
                keyPair.writePrivateKey(file.toString(), passphrase.getBytes(StandardCharsets.UTF_8));
            }
            keyPair.dispose();
            return file;
        } catch (JSchException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

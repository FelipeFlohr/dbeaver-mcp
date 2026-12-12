package dev.felipeflohr.dbeavermcp.testsupport;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.KeyPair;

import javax.crypto.Cipher;
import javax.crypto.EncryptedPrivateKeyInfo;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PBEParameterSpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.util.Base64;

public final class SshKeyFiles {

    private static final String PKCS8_V1_CIPHER = "PBEWithSHA1AndDESede";

    private SshKeyFiles() {
    }

    public static Path plainKey(Path file) {
        return write(file, null);
    }

    public static Path encryptedKey(Path file, String passphrase) {
        return write(file, passphrase);
    }

    public static Path encryptedPkcs8(Path file, String passphrase) {
        try {
            PrivateKey privateKey = KeyPairGenerator.getInstance("RSA").generateKeyPair().getPrivate();
            byte[] salt = new byte[8];
            new SecureRandom().nextBytes(salt);
            PBEParameterSpec parameters = new PBEParameterSpec(salt, 2048);
            SecretKey secret = SecretKeyFactory.getInstance(PKCS8_V1_CIPHER).generateSecret(new PBEKeySpec(passphrase.toCharArray()));
            Cipher cipher = Cipher.getInstance(PKCS8_V1_CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, secret, parameters);
            EncryptedPrivateKeyInfo encrypted = new EncryptedPrivateKeyInfo(cipher.getParameters(), cipher.doFinal(privateKey.getEncoded()));
            String pem = "-----BEGIN ENCRYPTED PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(encrypted.getEncoded())
                    + "\n-----END ENCRYPTED PRIVATE KEY-----\n";
            return Files.writeString(file, pem, StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

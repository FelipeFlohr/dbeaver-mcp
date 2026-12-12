package dev.felipeflohr.dbeavermcp.ssh;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.KeyPair;

import java.nio.file.Path;

public final class SshKeys {

    private SshKeys() {
    }

    public static boolean isEncrypted(Path keyFile) {
        try {
            KeyPair keyPair = KeyPair.load(new JSch(), keyFile.toString());
            boolean encrypted = keyPair.isEncrypted();
            keyPair.dispose();
            return encrypted;
        } catch (JSchException e) {
            return false;
        }
    }
}

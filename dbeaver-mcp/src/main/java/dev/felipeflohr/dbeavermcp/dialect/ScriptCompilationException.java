package dev.felipeflohr.dbeavermcp.dialect;

import java.nio.file.Path;

public class ScriptCompilationException extends Exception {

    public ScriptCompilationException(Path script, String message) {
        super(script + ": " + message);
    }

    public ScriptCompilationException(Path script, String message, Throwable cause) {
        super(script + ": " + message, cause);
    }
}

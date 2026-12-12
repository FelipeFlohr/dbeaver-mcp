package dev.felipeflohr.dbeavermcp.tools;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.nio.file.Path;
import java.util.Map;

public class ListConnectionsTestProfile implements QuarkusTestProfile {

    static final Path ROOT = Path.of("target", "list-connections-test").toAbsolutePath();

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "dbeavermcp.dbeaver.workspace-dir", ROOT.resolve("workspace").toString(),
                "dbeavermcp.install-dir", ROOT.resolve("install").toString(),
                "dbeavermcp.dbeaver.drivers-file", ROOT.resolve("dbeaver/drivers.xml").toString(),
                "dbeavermcp.dbeaver.drivers-home", ROOT.resolve("dbeaver/drivers").toString(),
                "dbeavermcp.dbeaver.home", ROOT.resolve("dbeaver/home").toString()
        );
    }
}

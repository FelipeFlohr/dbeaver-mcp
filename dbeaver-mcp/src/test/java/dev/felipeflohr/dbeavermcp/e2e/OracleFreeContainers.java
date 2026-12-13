package dev.felipeflohr.dbeavermcp.e2e;

import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.utility.DockerImageName;

final class OracleFreeContainers {

    private OracleFreeContainers() {
    }

    static JdbcDatabaseContainer<?> latest() {
        return new OracleContainer(DockerImageName.parse("gvenzl/oracle-free").withTag("latest-faststart"));
    }
}

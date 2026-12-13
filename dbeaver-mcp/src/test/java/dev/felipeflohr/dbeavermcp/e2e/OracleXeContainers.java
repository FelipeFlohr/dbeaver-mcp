package dev.felipeflohr.dbeavermcp.e2e;

import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.containers.OracleContainer;
import org.testcontainers.utility.DockerImageName;

final class OracleXeContainers {

    private OracleXeContainers() {
    }

    static JdbcDatabaseContainer<?> oracle11() {
        return new OracleContainer(DockerImageName.parse("gvenzl/oracle-xe").withTag("11-slim")).usingSid();
    }
}

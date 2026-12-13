package dev.felipeflohr.dbeavermcp.e2e;

import org.firebirdsql.testcontainers.FirebirdContainer;
import org.testcontainers.utility.DockerImageName;

final class Firebird25Container extends FirebirdContainer<Firebird25Container> {

    private static final String DATA_DIRECTORY = "/firebird/data/";

    Firebird25Container() {
        super(DockerImageName.parse(JACOB_ALBERTY_IMAGE).withTag("2.5-ss"));
    }

    @Override
    public String getJdbcUrl() {
        return "jdbc:firebirdsql://" + getHost() + ":" + getMappedPort(FIREBIRD_PORT)
                + "/" + DATA_DIRECTORY + getDatabaseName()
                + constructUrlParameters("?", "&");
    }
}

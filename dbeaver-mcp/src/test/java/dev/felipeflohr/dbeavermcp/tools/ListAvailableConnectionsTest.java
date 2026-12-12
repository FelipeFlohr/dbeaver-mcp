package dev.felipeflohr.dbeavermcp.tools;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(ListConnectionsTestProfile.class)
class ListAvailableConnectionsTest {

    @Inject
    DbeaverTools tools;

    @Test
    void listingIsCompactJsonWithoutNulls() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(ListConnectionsTestProfile.ROOT.resolve("workspace"));
        workspace.project("General").connection("pg-1").name("erp").host("db").port("5432").database("app").user("reader").password("pw");
        workspace.project("Clientes").connection("mysql-1").name("legado").provider("mysql").driver("mysql8")
                .url("jdbc:mysql://legado:3306/app").user("reader").password("pw");
        workspace.write();

        String listing = tools.listAvailableConnections();

        assertThat(listing)
                .startsWith("{\"connections\":[{\"connectionName\":\"erp\",\"project\":\"General\",\"name\":\"erp\",\"provider\":\"postgresql\","
                        + "\"driver\":\"postgres-jdbc\",\"url\":\"jdbc:postgresql://db:5432/app\",\"ssh\":false,\"available\":true,"
                        + "\"dialect\":\"OFFICIAL\",\"driverSource\":\"EMBEDDED\"},")
                .contains("{\"connectionName\":\"legado\",\"project\":\"Clientes\",\"name\":\"legado\",\"provider\":\"mysql\",\"driver\":\"mysql8\","
                        + "\"url\":\"jdbc:mysql://legado:3306/app\",\"ssh\":false,\"available\":false,\"unavailableReason\":\"DRIVER_NOT_FOUND\","
                        + "\"detail\":\"No JDBC driver found for mysql/mysql8")
                .doesNotContain("null")
                .doesNotContain("\n");
    }
}

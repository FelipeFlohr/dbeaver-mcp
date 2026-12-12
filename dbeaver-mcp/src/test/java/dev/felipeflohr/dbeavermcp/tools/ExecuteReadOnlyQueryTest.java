package dev.felipeflohr.dbeavermcp.tools;

import dev.felipeflohr.dbeavermcp.testsupport.DbeaverWorkspaceFixture;
import io.quarkiverse.mcp.server.TextContent;
import io.quarkiverse.mcp.server.ToolResponse;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(ListConnectionsTestProfile.class)
class ExecuteReadOnlyQueryTest {

    @Inject
    DbeaverTools tools;

    @BeforeEach
    void writeWorkspace() {
        DbeaverWorkspaceFixture workspace = new DbeaverWorkspaceFixture(ListConnectionsTestProfile.ROOT.resolve("workspace"));
        workspace.project("General").connection("pg-1").name("erp").host("db").port("5432").database("app").user("reader").password("pw");
        workspace.project("Clientes").connection("mysql-1").name("legado").provider("mysql").driver("mysql8")
                .url("jdbc:mysql://legado:3306/app").user("reader").password("pw");
        workspace.write();
    }

    @Test
    void unknownConnectionIsAToolErrorListingTheAvailableOnes() {
        ToolResponse response = tools.executeReadOnlyQuery("billing", List.of("SELECT 1"), null, null);

        assertThat(response.isError()).isTrue();
        assertThat(text(response)).contains("billing").contains("erp").contains("legado");
    }

    @Test
    void unavailableConnectionIsAToolErrorWithTheReason() {
        ToolResponse response = tools.executeReadOnlyQuery("legado", List.of("SELECT 1"), null, null);

        assertThat(response.isError()).isTrue();
        assertThat(text(response)).contains("DRIVER_NOT_FOUND");
    }

    @Test
    void invalidLimitsAreAToolError() {
        ToolResponse response = tools.executeReadOnlyQuery("erp", List.of("SELECT 1"), null, 5001);

        assertThat(response.isError()).isTrue();
        assertThat(text(response)).contains("maxRows");
    }

    private static String text(ToolResponse response) {
        return ((TextContent) response.firstContent()).text();
    }
}
